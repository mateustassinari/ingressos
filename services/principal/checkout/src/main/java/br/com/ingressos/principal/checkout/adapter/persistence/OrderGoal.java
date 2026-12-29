package br.com.ingressos.principal.checkout.adapter.persistence;

import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.telemetry.CommittedMetrics;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * A meta da compra (ADR 16): todo pedido tem resultado, pago ou não pago, em até 1 minuto.
 *
 * <p>Medir só os pedidos que terminaram esconderia o pior caso: com o PSP fora do ar, nenhum termina, e a meta
 * pareceria cumprida. Por isso, quem passa do prazo é contado mesmo sem resultado. Cada pedido conta uma vez: a
 * coluna {@code late} diz quem já foi contado como atrasado.
 */
@Component
public class OrderGoal {

    static final Duration TIME_TO_RESULT = Duration.ofMinutes(1);

    private final JdbcClient jdbc;
    private final Clock clock;
    private final CommittedMetrics.Count onTime;
    private final CommittedMetrics.Count late;

    OrderGoal(JdbcClient jdbc, Clock clock, CommittedMetrics metrics) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.onTime = metrics.count("ingressos.orders.goal", "result", "ON_TIME");
        this.late = metrics.count("ingressos.orders.goal", "result", "LATE");
    }

    /** O pedido acaba de ter um resultado. Chamado na mesma transação que o grava. */
    void finished(OrderId order, Duration took) {
        if (took.compareTo(TIME_TO_RESULT) <= 0) {
            onTime.add();
            return;
        }
        int counted = jdbc.sql("UPDATE checkout.orders SET late = true WHERE id = :id AND NOT late")
                .param("id", order.value()).update();
        if (counted > 0) {
            late.add();
        }
    }

    /** Conta os pedidos que passaram do prazo e ainda não têm resultado. */
    @Transactional
    public void countOverdue() {
        int overdue = jdbc.sql("""
                UPDATE checkout.orders SET late = true
                WHERE status IN ('CREATED', 'AWAITING_PAYMENT') AND NOT late AND created_at < :limit
                """)
                .param("limit", Timestamp.from(Instant.now(clock).minus(TIME_TO_RESULT))).update();
        if (overdue > 0) {
            late.add(overdue);
        }
    }
}
