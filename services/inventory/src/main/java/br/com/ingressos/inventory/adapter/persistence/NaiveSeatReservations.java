package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.SeatReservations;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Estratégia ingênua, mantida só como base de comparação: confere se o assento está livre e,
 * se estiver, grava. Funciona com uma pessoa por vez e falha com disputa.
 *
 * <p><b>Onde quebra:</b> o {@code SELECT} não trava a linha. Duas transações leem "livre" ao mesmo
 * tempo; as duas fazem o {@code UPDATE} (a segunda espera a primeira terminar e grava por cima,
 * porque o {@code UPDATE} não confere o status de novo) e as duas inserem o assento na própria
 * reserva. Resultado: o mesmo assento em duas reservas ativas. O teste de corrida mede quantas vezes.
 */
public class NaiveSeatReservations implements SeatReservations {

    private final JdbcClient jdbc;

    public NaiveSeatReservations(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Outcome reserve(HoldId holdId, BuyerId buyer, SeatRequest request, Instant expiresAt) {
        UUID eventDay = request.eventDayId().value();
        Money price = currentPrice(eventDay, request.section());

        jdbc.sql("""
                INSERT INTO hold (id, event_day_id, section, buyer_id, locked_price_cents, expires_at, status)
                VALUES (:id, :eventDay, :section, :buyer, :price, :expiresAt, 'ACTIVE')
                """)
                .param("id", holdId.value())
                .param("eventDay", eventDay)
                .param("section", request.section())
                .param("buyer", buyer.value())
                .param("price", price.cents())
                .param("expiresAt", Timestamp.from(expiresAt))
                .update();

        List<SeatLabel> obtained = new ArrayList<>();
        for (SeatLabel label : request.seats()) {
            SeatRow seat = jdbc.sql("""
                    SELECT id, status FROM seat
                    WHERE event_day_id = :eventDay AND section = :section AND row_label = :row AND number = :number
                    """)
                    .param("eventDay", eventDay)
                    .param("section", request.section())
                    .param("row", label.row())
                    .param("number", label.number())
                    .query(SeatRow.class)
                    .optional()
                    .orElseThrow(() -> new DomainRuleViolation(
                            "O assento " + label + " não existe no setor " + request.section()));

            if (seat.status().equals("FREE")) {
                // Ingênuo: grava sem conferir de novo se o assento continua livre.
                jdbc.sql("UPDATE seat SET status = 'HELD' WHERE id = :id").param("id", seat.id()).update();
                jdbc.sql("INSERT INTO hold_seat (hold_id, seat_id) VALUES (:hold, :seat)")
                        .param("hold", holdId.value())
                        .param("seat", seat.id())
                        .update();
                obtained.add(label);
            }
        }
        return new Outcome(obtained, price);
    }

    /** Preço do lote vigente do setor numerado; é o que fica travado na reserva. */
    private Money currentPrice(UUID eventDay, String section) {
        return jdbc.sql("""
                SELECT t.price_cents FROM section s
                JOIN price_tier t ON t.event_day_id = s.event_day_id AND t.section = s.name
                                 AND t.position = s.current_tier
                WHERE s.event_day_id = :eventDay AND s.name = :section AND s.mode = 'RESERVED_SEATING'
                """)
                .param("eventDay", eventDay)
                .param("section", section)
                .query(Long.class)
                .optional()
                .map(Money::ofCents)
                .orElseThrow(() -> new DomainRuleViolation("Não existe setor numerado " + section + " nesta sessão"));
    }

    private record SeatRow(UUID id, String status) {
    }
}
