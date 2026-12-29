package br.com.ingressos.inventory.adapter.metrics;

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
 * Quantos assentos há agora em cada situação, somando todas as sessões (ADR 15).
 * Sem envio de métricas, o banco não é consultado.
 */
@Component
@ConditionalOnBooleanProperty("management.otlp.metrics.export.enabled")
class SeatState {

    private final JdbcClient jdbc;
    private final StateGauge gauge;

    SeatState(JdbcClient jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.gauge = new StateGauge(registry, "ingressos.seats", List.of("FREE", "RESERVED", "SOLD"));
    }

    @Scheduled(fixedDelayString = "PT10S")
    void refresh() {
        gauge.refresh(this::count);
    }

    private Map<String, Long> count() {
        var result = new HashMap<String, Long>();
        jdbc.sql("""
                WITH sold AS (SELECT count(*) AS seats FROM hold_seat JOIN hold ON hold.id = hold_id
                              WHERE status = 'CONFIRMED'),
                     taken AS (SELECT count(*) AS seats FROM seat WHERE status <> 'FREE')
                SELECT 'FREE' AS state, count(*) AS seats FROM seat WHERE status = 'FREE'
                UNION ALL
                SELECT 'SOLD', seats FROM sold
                UNION ALL
                SELECT 'RESERVED', greatest(taken.seats - sold.seats, 0) FROM taken, sold
                """)
                .query(row -> {
                    result.put(row.getString("state"), row.getLong("seats"));
                });
        return result;
    }
}
