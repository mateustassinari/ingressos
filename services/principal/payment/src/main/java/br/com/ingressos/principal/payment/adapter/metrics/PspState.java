package br.com.ingressos.principal.payment.adapter.metrics;

import br.com.ingressos.principal.payment.application.PspHealth;
import br.com.ingressos.telemetry.StateGauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Se o PSP está fora do ar agora, para o alerta de venda parada (ADR 16): 1 na situação atual, 0 na outra. Sem envio de
 * métricas, o banco não é consultado.
 */
@Component
@ConditionalOnBooleanProperty("management.otlp.metrics.export.enabled")
class PspState {

    private final PspHealth health;
    private final StateGauge gauge;

    PspState(PspHealth health, MeterRegistry registry) {
        this.health = health;
        this.gauge = new StateGauge(registry, "ingressos.psp", List.of("AVAILABLE", "DOWN"));
    }

    @Scheduled(fixedDelayString = "PT10S")
    void refresh() {
        gauge.refresh(() -> Map.of(health.isAvailable() ? "AVAILABLE" : "DOWN", 1L));
    }
}
