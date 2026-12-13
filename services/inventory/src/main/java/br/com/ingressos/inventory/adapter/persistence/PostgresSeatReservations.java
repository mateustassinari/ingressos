package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.SeatReservations;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Estratégia correta com o Postgres: conferir que o assento está livre e marcá-lo como retido
 * acontecem num único comando, com a linha travada.
 *
 * <p><b>Por que não duplica:</b> o {@code SELECT ... FOR UPDATE} trava os assentos pedidos, na ordem
 * fileira e número. Quem chega depois no mesmo assento espera; quando a primeira transação termina,
 * o {@code UPDATE} confere de novo {@code status = 'FREE'} na versão mais nova da linha e deixa o
 * assento de fora. Cada assento vai para uma reserva só, e a reserva pode sair parcial (ADR 2).
 *
 * <p><b>Custo:</b> compradores que disputam o mesmo assento são atendidos um de cada vez. Grupos que
 * não se sobrepõem não se esperam. Medir esse custo contra as outras estratégias é o ADR 4.
 */
public class PostgresSeatReservations implements SeatReservations {

    private final JdbcClient jdbc;
    private final JdbcHolds holds;

    public PostgresSeatReservations(JdbcClient jdbc, JdbcHolds holds) {
        this.jdbc = jdbc;
        this.holds = holds;
    }

    @Override
    public Outcome reserve(HoldId holdId, BuyerId buyer, SeatRequest request, Instant expiresAt) {
        Money price = holds.currentPrice(request);
        holds.insert(holdId, buyer, request, price, expiresAt);

        // (:r0, :n0), (:r1, :n1)... um par fileira e número por assento pedido.
        List<SeatLabel> seats = request.seats();
        var pairs = new StringBuilder();
        for (int i = 0; i < seats.size(); i++) {
            pairs.append(i == 0 ? "" : ", ").append("(:r").append(i).append(", :n").append(i).append(')');
        }

        var exists = jdbc.sql("""
                SELECT row_label, number FROM seat
                WHERE event_day_id = :eventDay AND section = :section AND (row_label, number) IN (%s)
                """.formatted(pairs));
        exists = bind(exists, request);
        var existing = new TreeSet<>(exists.query((rs, n) -> new SeatLabel(rs.getString(1), rs.getInt(2))).list());
        for (SeatLabel seat : seats) {
            if (!existing.contains(seat)) {
                throw new DomainRuleViolation("O assento " + seat + " não existe no setor " + request.section());
            }
        }

        var hold = jdbc.sql("""
                UPDATE seat SET status = 'HELD'
                WHERE id IN (SELECT id FROM seat
                             WHERE event_day_id = :eventDay AND section = :section
                               AND (row_label, number) IN (%s)
                             ORDER BY row_label, number
                             FOR UPDATE)
                  AND status = 'FREE'
                RETURNING id, row_label, number
                """.formatted(pairs));
        hold = bind(hold, request);
        List<HeldSeat> held = hold.query((rs, n) ->
                new HeldSeat(rs.getObject("id", UUID.class), rs.getString("row_label"), rs.getInt("number"))).list();

        List<SeatLabel> obtained = new ArrayList<>();
        for (HeldSeat seat : held) {
            holds.addSeat(holdId, seat.id());
            obtained.add(new SeatLabel(seat.rowLabel(), seat.number()));
        }
        return new Outcome(obtained, price);
    }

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

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec statement, SeatRequest request) {
        var spec = statement.param("eventDay", request.eventDayId().value()).param("section", request.section());
        List<SeatLabel> seats = request.seats();
        for (int i = 0; i < seats.size(); i++) {
            spec = spec.param("r" + i, seats.get(i).row()).param("n" + i, seats.get(i).number());
        }
        return spec;
    }

    private record HeldSeat(UUID id, String rowLabel, int number) {
    }
}
