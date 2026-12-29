package br.com.ingressos.queue.adapter.metrics;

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
 * Quantas pessoas há na fila agora, somando todas as salas (ADR 15).
 * Sem envio de métricas, o banco não é consultado.
 */
@Component
@ConditionalOnBooleanProperty("management.otlp.metrics.export.enabled")
class QueueState {

    private final JdbcClient jdbc;
    private final StateGauge gauge;

    QueueState(JdbcClient jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.gauge = new StateGauge(registry, "ingressos.queue.people", List.of("WAITING", "CALLED", "ADMITTED"));
    }

    @Scheduled(fixedDelayString = "PT10S")
    void refresh() {
        gauge.refresh(this::count);
    }

    private Map<String, Long> count() {
        var result = new HashMap<String, Long>();
        jdbc.sql("""
                SELECT 'WAITING' AS state, count(*) AS people FROM queue_position WHERE status IN ('PENDING', 'WAITING')
                UNION ALL
                SELECT 'CALLED', count(*) FROM queue_position WHERE status = 'CALLED'
                UNION ALL
                SELECT 'ADMITTED', count(*) FROM queue_position WHERE status = 'ADMITTED' AND admitted_until > now()
                """)
                .query(row -> {
                    result.put(row.getString("state"), row.getLong("people"));
                });
        return result;
    }
}
