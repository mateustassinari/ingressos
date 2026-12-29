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
 * Quantos lugares há agora em cada situação, assentos e vagas de pista, somando todas as sessões (ADR 15).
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
                WITH sold AS (SELECT (SELECT count(*) FROM hold_seat JOIN hold ON hold.id = hold_id
                                      WHERE status = 'CONFIRMED')
                                   + (SELECT coalesce(sum(quantity), 0) FROM hold_standing
                                      JOIN hold ON hold.id = hold_id WHERE status = 'CONFIRMED') AS seats),
                     standing AS (SELECT coalesce(sum(available), 0) AS free,
                                         coalesce(sum(capacity - available), 0) AS taken
                                  FROM section WHERE mode = 'GENERAL_ADMISSION'),
                     taken AS (SELECT (SELECT count(*) FROM seat WHERE status <> 'FREE') + standing.taken AS seats
                               FROM standing)
                SELECT 'FREE' AS state, (SELECT count(*) FROM seat WHERE status = 'FREE') + standing.free AS seats
                FROM standing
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
