package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.StandingReservations;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.PriceLadder;
import br.com.ingressos.inventory.domain.StandingRequest;
import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Pista com um contador por setor, na mesma linha que guarda o lote vigente.
 *
 * <p><b>Por que não vende a mais:</b> a linha do setor fica travada da leitura das vagas até o fim da transação. Quem
 * chega depois espera e lê o número já descontado.
 *
 * <p><b>Custo:</b> todas as reservas de um setor passam por essa linha, uma de cada vez. Medir esse custo contra as
 * outras formas de contar é o ADR 4.
 */
@Repository
class JdbcStandingReservations implements StandingReservations {

    private final JdbcClient jdbc;
    private final JdbcHolds holds;

    JdbcStandingReservations(JdbcClient jdbc, JdbcHolds holds) {
        this.jdbc = jdbc;
        this.holds = holds;
    }

    @Override
    public Outcome reserve(HoldId holdId, BuyerId buyer, StandingRequest request, Instant expiresAt) {
        // Sem travar: depois de esgotar, quem ainda tenta recebe a resposta sem entrar na espera pelo setor.
        if (available(request, "") == 0) {
            return new Outcome(List.of(), List.of());
        }
        int obtained = Math.min(available(request, "FOR NO KEY UPDATE"), request.quantity());
        if (obtained == 0) {
            return new Outcome(List.of(), List.of());
        }
        jdbc.sql("UPDATE section SET available = available - :obtained WHERE event_day_id = :eventDay AND name = :section")
                .param("obtained", obtained)
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .update();
        holds.insert(holdId, buyer, request, expiresAt);
        PriceLadder.Assignment prices = holds.takeTierPrices(request, obtained);
        holds.addStanding(holdId, prices.prices());
        return new Outcome(prices.prices(), prices.advances());
    }

    private int available(StandingRequest request, String lock) {
        return jdbc.sql("""
                SELECT available FROM section
                WHERE event_day_id = :eventDay AND name = :section AND mode = 'GENERAL_ADMISSION'
                """ + lock)
                .param("eventDay", request.eventDayId().value())
                .param("section", request.section())
                .query(Integer.class)
                .optional()
                .orElseThrow(() -> new DomainRuleViolation(
                        "Não existe setor de pista " + request.section() + " nesta sessão"));
    }
}
