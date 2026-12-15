package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.SeatReservations;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.shared.DomainRuleViolation;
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
    private final JdbcHolds holds;

    public NaiveSeatReservations(JdbcClient jdbc, JdbcHolds holds) {
        this.jdbc = jdbc;
        this.holds = holds;
    }

    @Override
    public Outcome reserve(HoldId holdId, BuyerId buyer, SeatRequest request, Instant expiresAt) {
        UUID eventDay = request.eventDayId().value();
        holds.requireReservedSeating(request);
        holds.insert(holdId, buyer, request, expiresAt);

        List<JdbcHolds.ObtainedSeat> obtained = new ArrayList<>();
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
                obtained.add(new JdbcHolds.ObtainedSeat(seat.id(), label));
            }
        }
        // O preço e a virada do lote são iguais aos da estratégia correta: o defeito ingênuo é só o assento.
        return holds.attachSeats(holdId, request, obtained);
    }

    /** O resto do ciclo é igual ao da estratégia correta: o defeito ingênuo está só em reservar. */
    @Override
    public Release release(HoldId holdId, BuyerId buyer) {
        return holds.release(holdId, buyer);
    }

    @Override
    public List<EndedHold> expireDue(Instant now, int limit) {
        return holds.expireDue(now, limit);
    }

    @Override
    public boolean startConfirmation(HoldId holdId, Instant now, Instant deadline) {
        return holds.startConfirmation(holdId, now, deadline);
    }

    @Override
    public boolean confirm(HoldId holdId, Instant now) {
        return holds.confirm(holdId, now);
    }

    @Override
    public boolean releaseForCheckout(HoldId holdId) {
        return holds.releaseForCheckout(holdId);
    }

    private record SeatRow(UUID id, String status) {
    }
}
