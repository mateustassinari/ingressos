package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.BuyerSeats;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Conta a partir das próprias reservas, sem um contador à parte: uma reserva que vence, é liberada ou é paga muda a
 * conta sozinha, e não há dois números para divergir.
 *
 * <p><b>Ordem dos locks:</b> este vem antes dos assentos e do setor, e só espera por pedidos da mesma conta.
 */
@Repository
class JdbcBuyerSeats implements BuyerSeats {

    private final JdbcClient jdbc;

    JdbcBuyerSeats(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int countForUpdate(BuyerId buyer, EventDayId eventDayId) {
        // Num comando à parte: a contagem precisa enxergar o que o pedido anterior gravou enquanto este esperava.
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:account, 0))")
                .param("account", eventDayId.value() + "/" + buyer.value())
                .query((rs, n) -> true)
                .single();
        return jdbc.sql("""
                SELECT coalesce(sum((SELECT count(*) FROM hold_seat WHERE hold_id = h.id)
                    + (SELECT coalesce(sum(quantity), 0) FROM hold_standing WHERE hold_id = h.id)), 0)
                FROM hold h
                WHERE h.event_day_id = :eventDay AND h.buyer_id = :buyer
                  AND h.status IN ('ACTIVE', 'AWAITING_CONFIRMATION', 'CONFIRMED')
                """)
                .param("eventDay", eventDayId.value())
                .param("buyer", buyer.value())
                .query(Integer.class)
                .single();
    }
}
