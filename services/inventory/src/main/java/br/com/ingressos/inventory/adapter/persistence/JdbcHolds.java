package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.Holds;
import br.com.ingressos.inventory.application.SeatReservations;
import br.com.ingressos.inventory.application.SeatReservations.EndedHold;
import br.com.ingressos.inventory.application.SeatReservations.Release;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.HoldStatus;
import br.com.ingressos.inventory.domain.PriceLadder;
import br.com.ingressos.inventory.domain.PricedSeat;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.inventory.domain.StandingRequest;
import br.com.ingressos.inventory.domain.TicketRequest;
import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * As tabelas {@code hold}, {@code hold_seat} e {@code hold_standing}: o que toda estratégia grava da mesma forma.
 * O que muda entre estratégias é só como o assento é retido.
 *
 * <p><b>Ordem dos locks:</b> todo comando que trava assentos os trava na ordem setor, fileira e número.
 * Duas transações que querem os mesmos assentos esperam uma pela outra na mesma ordem e nunca
 * ficam presas esperando ao contrário (deadlock). A reserva trava a linha do setor (a contagem do lote)
 * sempre <b>depois</b> dos assentos. Devolver vagas de pista também: primeiro os assentos, depois os setores, em ordem.
 */
@Repository
public class JdbcHolds implements Holds {

    private final JdbcClient jdbc;
    private final Clock clock;

    JdbcHolds(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Confere que o setor existe nesta sessão e é numerado, antes de gravar qualquer coisa. */
    void requireReservedSeating(SeatRequest request) {
        boolean exists = jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM section
                               WHERE event_day_id = :eventDay AND name = :section AND mode = 'RESERVED_SEATING')
                """)
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .query(Boolean.class)
                .single();
        if (!exists) {
            throw new DomainRuleViolation("Não existe setor numerado " + request.section() + " nesta sessão");
        }
    }

    /**
     * Dá preço a {@code tickets} ingressos recém-obtidos e anda a contagem do lote (virada exata).
     *
     * <p>O {@code SELECT ... FOR NO KEY UPDATE} trava a linha do setor até o fim da transação: duas reservas
     * no mesmo setor contam uma depois da outra, e só uma delas pega a última vaga de um lote. O custo é que
     * as reservas de um setor passam por esse ponto uma de cada vez; medir esse custo é parte do ADR 4.
     *
     * <p>Por que {@code NO KEY UPDATE}, e não {@code FOR UPDATE}: ao gravar a reserva, a chave estrangeira de
     * {@code hold} para {@code section} já pegou um lock leve ({@code FOR KEY SHARE}) nessa linha, antes dos
     * assentos. {@code FOR UPDATE} conflita com esse lock leve de outra reserva, e as duas ficariam
     * esperando uma pela outra (deadlock, visto no teste de corrida). {@code FOR NO KEY UPDATE} não
     * conflita com ele, e serve, porque a contagem não muda a chave do setor.
     */
    PriceLadder.Assignment takeTierPrices(TicketRequest request, int tickets) {
        var position = jdbc.sql("""
                SELECT current_tier, taken_in_tier FROM section
                WHERE event_day_id = :eventDay AND name = :section
                FOR NO KEY UPDATE
                """)
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .query((rs, n) -> new PriceLadder.Position(rs.getInt("current_tier"), rs.getInt("taken_in_tier")))
                .single();
        // Lido com o setor travado: quem espera a vez paga pelo lote do instante em que é atendido, e as reservas são
        // contadas na mesma ordem em que o tempo passa.
        Instant now = clock.instant();
        List<PriceLadder.Tier> tiers = jdbc.sql("""
                SELECT name, price_cents, max_quantity, available_until FROM price_tier
                WHERE event_day_id = :eventDay AND section = :section
                ORDER BY position
                """)
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .query((rs, n) -> PriceLadder.Tier.at(now, rs.getString("name"),
                        Money.ofCents(rs.getLong("price_cents")), rs.getObject("max_quantity", Integer.class),
                        instant(rs.getTimestamp("available_until"))))
                .list();
        PriceLadder.Assignment assignment = PriceLadder.assign(tiers, position, tickets);
        jdbc.sql("""
                UPDATE section SET current_tier = :current, taken_in_tier = :taken
                WHERE event_day_id = :eventDay AND name = :section
                """)
                .param("current", assignment.next().current())
                .param("taken", assignment.next().takenInCurrent())
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .update();
        return assignment;
    }

    static @Nullable Instant instant(@Nullable Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    void insert(HoldId holdId, BuyerId buyer, TicketRequest request, Instant expiresAt) {
        String seats = request instanceof SeatRequest asked
                ? asked.seats().stream().map(SeatLabel::toString).collect(Collectors.joining(",")) : "";
        jdbc.sql("""
                INSERT INTO hold (id, event_day_id, section, buyer_id, expires_at, status, requested_seats,
                                  requested_standing)
                VALUES (:id, :eventDay, :section, :buyer, :expiresAt, 'ACTIVE', :seats, :standing)
                """)
                .param("id", holdId.value())
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .param("buyer", buyer.value())
                .param("expiresAt", Timestamp.from(expiresAt))
                .param("seats", seats)
                .param("standing", request instanceof StandingRequest asked ? asked.quantity() : null, Types.INTEGER)
                .update();
    }

    void addSeat(HoldId holdId, UUID seatId, Money price) {
        jdbc.sql("INSERT INTO hold_seat (hold_id, seat_id, price_cents) VALUES (:hold, :seat, :price)")
                .param("hold", holdId.value())
                .param("seat", seatId)
                .param("price", price.cents())
                .update();
    }

    /** Grava as vagas de pista obtidas, juntas por preço. */
    void addStanding(HoldId holdId, List<Money> prices) {
        var byPrice = prices.stream().collect(Collectors.groupingBy(Money::cents, Collectors.counting()));
        byPrice.forEach((cents, quantity) ->
                jdbc.sql("INSERT INTO hold_standing (hold_id, price_cents, quantity) VALUES (:hold, :price, :quantity)")
                        .param("hold", holdId.value())
                        .param("price", cents)
                        .param("quantity", quantity)
                        .update());
    }

    /**
     * Grava os assentos obtidos na reserva, cada um com o preço do lote vigente na hora: os assentos são
     * contados em ordem (fileira e número), e a reserva que atravessa a virada paga cada um pelo lote dele.
     *
     * @return os assentos com preço e as viradas de lote que esta reserva causou
     */
    SeatReservations.Outcome attachSeats(HoldId holdId, SeatRequest request, List<ObtainedSeat> obtained) {
        if (obtained.isEmpty()) {
            return new SeatReservations.Outcome(List.of(), List.of());
        }
        List<ObtainedSeat> ordered = obtained.stream().sorted(Comparator.comparing(ObtainedSeat::label)).toList();
        PriceLadder.Assignment prices = takeTierPrices(request, ordered.size());
        var priced = new ArrayList<PricedSeat>();
        for (int i = 0; i < ordered.size(); i++) {
            ObtainedSeat seat = ordered.get(i);
            Money price = prices.prices().get(i);
            addSeat(holdId, seat.id(), price);
            priced.add(new PricedSeat(seat.label(), price));
        }
        return new SeatReservations.Outcome(priced, prices.advances());
    }

    /** Um assento retido pela estratégia, ainda sem preço. */
    record ObtainedSeat(UUID id, SeatLabel label) {
    }

    /**
     * Passa a reserva de ativa para liberada, se ela for do comprador. O {@code UPDATE} trava a linha:
     * se a expiração estiver mexendo nela agora, espera, e então já não a encontra ativa.
     */
    Release release(HoldId holdId, BuyerId buyer) {
        int changed = jdbc.sql("""
                UPDATE hold SET status = 'RELEASED'
                WHERE id = :id AND buyer_id = :buyer AND status = 'ACTIVE'
                """)
                .param("id", holdId.value())
                .param("buyer", buyer.value())
                .update();
        if (changed == 1) {
            returnToStock(List.of(holdId.value()));
            return Release.RELEASED;
        }
        return jdbc.sql("SELECT status FROM hold WHERE id = :id AND buyer_id = :buyer")
                .param("id", holdId.value())
                .param("buyer", buyer.value())
                .query(String.class)
                .optional()
                .map(status -> switch (HoldStatus.valueOf(status)) {
                    case AWAITING_CONFIRMATION, CONFIRMED -> Release.IN_CHECKOUT;
                    default -> Release.ALREADY_ENDED;
                })
                .orElse(Release.NOT_FOUND);
    }

    /** Ativa e ainda no prazo normal: passa a aguardar confirmação, com o prazo longo. */
    boolean startConfirmation(HoldId holdId, Instant now, Instant deadline) {
        return jdbc.sql("""
                UPDATE hold SET status = 'AWAITING_CONFIRMATION', expires_at = :deadline
                WHERE id = :id AND status = 'ACTIVE' AND expires_at > :now
                """)
                .param("id", holdId.value())
                .param("now", Timestamp.from(now))
                .param("deadline", Timestamp.from(deadline))
                .update() == 1;
    }

    /**
     * Aguardando confirmação e ainda no prazo longo: confirma e vende os assentos. O {@code UPDATE}
     * condicional decide sozinho a corrida com a expiração e com a liberação: só um dos três muda a linha.
     */
    boolean confirm(HoldId holdId, Instant now) {
        int changed = jdbc.sql("""
                UPDATE hold SET status = 'CONFIRMED'
                WHERE id = :id AND status = 'AWAITING_CONFIRMATION' AND expires_at > :now
                """)
                .param("id", holdId.value())
                .param("now", Timestamp.from(now))
                .update();
        if (changed == 1) {
            setSeats(List.of(holdId.value()), "SOLD");
        }
        return changed == 1;
    }

    /** Ativa ou aguardando confirmação: libera e devolve os assentos. */
    boolean releaseForCheckout(HoldId holdId) {
        int changed = jdbc.sql("""
                UPDATE hold SET status = 'RELEASED'
                WHERE id = :id AND status IN ('ACTIVE', 'AWAITING_CONFIRMATION')
                """)
                .param("id", holdId.value())
                .update();
        if (changed == 1) {
            returnToStock(List.of(holdId.value()));
        }
        return changed == 1;
    }

    /**
     * Expira um lote de reservas vencidas. {@code SKIP LOCKED} pula as que outra transação está
     * mexendo (uma liberação, ou a expiração rodando em outra instância): ficam para a próxima rodada.
     */
    List<EndedHold> expireDue(Instant now, int limit) {
        List<EndedHold> expired = jdbc.sql("""
                UPDATE hold SET status = 'EXPIRED'
                WHERE id IN (SELECT id FROM hold
                             WHERE status IN ('ACTIVE', 'AWAITING_CONFIRMATION') AND expires_at <= :now
                             ORDER BY expires_at
                             LIMIT :limit
                             FOR UPDATE SKIP LOCKED)
                RETURNING id, event_day_id
                """)
                .param("now", Timestamp.from(now))
                .param("limit", limit)
                .query((rs, n) -> new EndedHold(new HoldId(rs.getObject("id", UUID.class)),
                        new EventDayId(rs.getObject("event_day_id", UUID.class))))
                .list();
        if (!expired.isEmpty()) {
            returnToStock(expired.stream().map(hold -> hold.holdId().value()).toList());
        }
        return expired;
    }

    /** Devolve ao estoque os assentos e as vagas de pista das reservas, travando-os na ordem de sempre. */
    private void returnToStock(List<UUID> holdIds) {
        setSeats(holdIds, "FREE");
        List<StandingReturn> standing = jdbc.sql("""
                SELECT h.event_day_id, h.section, sum(hs.quantity) AS quantity
                FROM hold h JOIN hold_standing hs ON hs.hold_id = h.id
                WHERE h.id IN (:holds)
                GROUP BY h.event_day_id, h.section
                ORDER BY h.event_day_id, h.section
                """)
                .param("holds", holdIds)
                .query((rs, n) -> new StandingReturn(rs.getObject("event_day_id", UUID.class), rs.getString("section"),
                        rs.getInt("quantity")))
                .list();
        // Um setor por vez, em ordem: cada UPDATE soma sobre o valor mais novo da linha.
        for (StandingReturn section : standing) {
            jdbc.sql("""
                    UPDATE section SET available = available + :quantity
                    WHERE event_day_id = :eventDay AND name = :section
                    """)
                    .param("quantity", section.quantity())
                    .param("eventDay", section.eventDayId())
                    .param("section", section.section())
                    .update();
        }
    }

    /** Quantas vagas de pista voltam para um setor. */
    private record StandingReturn(UUID eventDayId, String section, int quantity) {
    }

    /** Muda o status dos assentos das reservas, travando-os na ordem de sempre. */
    private void setSeats(List<UUID> holdIds, String status) {
        jdbc.sql("""
                UPDATE seat SET status = :status
                WHERE id IN (SELECT s.id FROM seat s
                             JOIN hold_seat hs ON hs.seat_id = s.id
                             WHERE hs.hold_id IN (:holds)
                             ORDER BY s.section, s.row_label, s.number
                             FOR UPDATE OF s)
                """)
                .param("status", status)
                .param("holds", holdIds)
                .update();
    }

    @Override
    public Optional<Hold> find(HoldId id) {
        return jdbc.sql("""
                SELECT id, event_day_id, section, buyer_id, expires_at, status, requested_seats, requested_standing
                FROM hold WHERE id = :id
                """)
                .param("id", id.value())
                .query(HoldRow.class)
                .optional()
                .map(row -> row.requestedStanding() == null ? row.toHold(obtainedSeats(id))
                        : row.toStandingHold(row.requestedStanding(), obtainedStanding(id)));
    }

    private List<PricedSeat> obtainedSeats(HoldId id) {
        return jdbc.sql("""
                SELECT s.row_label, s.number, hs.price_cents FROM hold_seat hs JOIN seat s ON s.id = hs.seat_id
                WHERE hs.hold_id = :id
                """)
                .param("id", id.value())
                .query((rs, rowNum) -> new PricedSeat(new SeatLabel(rs.getString("row_label"), rs.getInt("number")),
                        Money.ofCents(rs.getLong("price_cents"))))
                .list();
    }

    /** O preço de cada vaga de pista obtida, do lote mais barato para o mais caro. */
    private List<Money> obtainedStanding(HoldId id) {
        return jdbc.sql("SELECT price_cents, quantity FROM hold_standing WHERE hold_id = :id ORDER BY price_cents")
                .param("id", id.value())
                .query((rs, rowNum) -> Collections.nCopies(rs.getInt("quantity"), Money.ofCents(rs.getLong("price_cents"))))
                .list().stream().flatMap(List::stream).toList();
    }

    private record HoldRow(UUID id, UUID eventDayId, String section, UUID buyerId, Timestamp expiresAt,
            String status, String requestedSeats, @Nullable Integer requestedStanding) {

        Hold toStandingHold(int requested, List<Money> prices) {
            return Hold.standing(new HoldId(id), new BuyerId(buyerId),
                    new StandingRequest(new EventDayId(eventDayId), section, requested),
                    prices, expiresAt.toInstant(), HoldStatus.valueOf(status));
        }

        Hold toHold(List<PricedSeat> obtained) {
            var requested = Arrays.stream(requestedSeats.split(",")).map(SeatLabel::parse).toList();
            return new Hold(new HoldId(id), new BuyerId(buyerId),
                    new SeatRequest(new EventDayId(eventDayId), section, requested),
                    obtained, expiresAt.toInstant(), HoldStatus.valueOf(status));
        }
    }
}
