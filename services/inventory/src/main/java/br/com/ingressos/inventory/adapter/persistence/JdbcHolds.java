package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.Holds;
import br.com.ingressos.inventory.application.SeatReservations.EndedHold;
import br.com.ingressos.inventory.application.SeatReservations.Release;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.HoldStatus;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * As tabelas {@code hold} e {@code hold_seat}: o que toda estratégia grava da mesma forma.
 * O que muda entre estratégias é só como o assento é retido.
 *
 * <p><b>Ordem dos locks:</b> todo comando que trava assentos os trava na ordem setor, fileira e número.
 * Duas transações que querem os mesmos assentos esperam uma pela outra na mesma ordem e nunca
 * ficam presas esperando ao contrário (deadlock).
 */
@Repository
public class JdbcHolds implements Holds {

    private final JdbcClient jdbc;

    JdbcHolds(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Preço do lote vigente do setor numerado; é o que fica travado na reserva. */
    Money currentPrice(SeatRequest request) {
        return jdbc.sql("""
                SELECT t.price_cents FROM section s
                JOIN price_tier t ON t.event_day_id = s.event_day_id AND t.section = s.name
                                 AND t.position = s.current_tier
                WHERE s.event_day_id = :eventDay AND s.name = :section AND s.mode = 'RESERVED_SEATING'
                """)
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .query(Long.class)
                .optional()
                .map(Money::ofCents)
                .orElseThrow(() -> new DomainRuleViolation(
                        "Não existe setor numerado " + request.section() + " nesta sessão"));
    }

    void insert(HoldId holdId, BuyerId buyer, SeatRequest request, Money price, Instant expiresAt) {
        jdbc.sql("""
                INSERT INTO hold (id, event_day_id, section, buyer_id, locked_price_cents, expires_at, status,
                                  requested_seats)
                VALUES (:id, :eventDay, :section, :buyer, :price, :expiresAt, 'ACTIVE', :requested)
                """)
                .param("id", holdId.value())
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .param("buyer", buyer.value())
                .param("price", price.cents())
                .param("expiresAt", Timestamp.from(expiresAt))
                .param("requested", request.seats().stream().map(SeatLabel::toString).collect(Collectors.joining(",")))
                .update();
    }

    void addSeat(HoldId holdId, UUID seatId) {
        jdbc.sql("INSERT INTO hold_seat (hold_id, seat_id) VALUES (:hold, :seat)")
                .param("hold", holdId.value())
                .param("seat", seatId)
                .update();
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
            freeSeats(List.of(holdId.value()));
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
            freeSeats(List.of(holdId.value()));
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
            freeSeats(expired.stream().map(hold -> hold.holdId().value()).toList());
        }
        return expired;
    }

    /** Devolve ao estoque os assentos das reservas, travando-os na ordem de sempre. */
    private void freeSeats(List<UUID> holdIds) {
        setSeats(holdIds, "FREE");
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
                SELECT id, event_day_id, section, buyer_id, locked_price_cents, expires_at, status, requested_seats
                FROM hold WHERE id = :id
                """)
                .param("id", id.value())
                .query(HoldRow.class)
                .optional()
                .map(row -> row.toHold(obtainedSeats(id)));
    }

    private List<SeatLabel> obtainedSeats(HoldId id) {
        return jdbc.sql("""
                SELECT s.row_label, s.number FROM hold_seat hs JOIN seat s ON s.id = hs.seat_id
                WHERE hs.hold_id = :id
                """)
                .param("id", id.value())
                .query((rs, rowNum) -> new SeatLabel(rs.getString("row_label"), rs.getInt("number")))
                .list();
    }

    private record HoldRow(UUID id, UUID eventDayId, String section, UUID buyerId, long lockedPriceCents,
            Timestamp expiresAt, String status, String requestedSeats) {

        Hold toHold(List<SeatLabel> obtained) {
            var requested = Arrays.stream(requestedSeats.split(",")).map(SeatLabel::parse).toList();
            return new Hold(new HoldId(id), new BuyerId(buyerId),
                    new SeatRequest(new EventDayId(eventDayId), section, requested),
                    obtained, Money.ofCents(lockedPriceCents), expiresAt.toInstant(), HoldStatus.valueOf(status));
        }
    }
}
