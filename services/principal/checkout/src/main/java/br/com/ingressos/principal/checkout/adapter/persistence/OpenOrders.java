package br.com.ingressos.principal.checkout.adapter.persistence;

import br.com.ingressos.telemetry.StateGauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Quantos pedidos estão sem resultado agora, no prazo e atrasados (ADR 16). Sem envio de métricas, o banco não é
 * consultado.
 */
@Component
@ConditionalOnBooleanProperty("management.otlp.metrics.export.enabled")
class OpenOrders {

    private final JdbcClient jdbc;
    private final OrderGoal goal;
    private final StateGauge gauge;

    OpenOrders(JdbcClient jdbc, OrderGoal goal, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.goal = goal;
        this.gauge = new StateGauge(registry, "ingressos.orders.open", List.of("ON_TIME", "LATE"));
    }

    @Scheduled(fixedDelayString = "PT10S")
    void refresh() {
        goal.countOverdue();
        gauge.refresh(this::count);
    }

    private Map<String, Long> count() {
        var result = new HashMap<String, Long>();
        jdbc.sql("""
                SELECT CASE WHEN late THEN 'LATE' ELSE 'ON_TIME' END AS state, count(*) AS orders
                FROM checkout.orders WHERE status IN ('CREATED', 'AWAITING_PAYMENT') GROUP BY late
                """)
                .query(row -> {
                    result.put(row.getString("state"), row.getLong("orders"));
                });
        return result;
    }
}
