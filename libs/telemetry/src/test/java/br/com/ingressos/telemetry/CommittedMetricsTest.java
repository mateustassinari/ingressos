package br.com.ingressos.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class CommittedMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final CommittedMetrics metrics = new CommittedMetrics(registry);

    @AfterEach
    void endTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void countStartsAtZeroBeforeAnythingHappens() {
        metrics.count("reservas", "resultado", "feita");

        assertThat(registry.get("reservas").tag("resultado", "feita").counter().count()).isZero();
    }

    @Test
    void insideATransactionItCountsOnlyAfterTheCommit() {
        var count = metrics.count("reservas");
        var durations = metrics.durations("pedidos");
        TransactionSynchronizationManager.initSynchronization();

        count.add(3);
        durations.record(Duration.ofSeconds(2));
        assertThat(total("reservas")).isZero();

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(total("reservas")).isEqualTo(3);
        assertThat(registry.get("pedidos").timer().count()).isEqualTo(1);
    }

    @Test
    void whatWasUndoneIsNotCounted() {
        var count = metrics.count("reservas");
        TransactionSynchronizationManager.initSynchronization();
        count.add();

        TransactionSynchronizationManager.getSynchronizations().forEach(
                undone -> undone.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        assertThat(total("reservas")).isZero();
    }

    @Test
    void withoutATransactionItCountsRightAway() {
        metrics.count("reservas").add();

        assertThat(total("reservas")).isEqualTo(1);
    }

    @Test
    void stateIsUnknownUntilReadAndAfterAFailedRead() {
        var gauge = new StateGauge(registry, "assentos", List.of("LIVRE", "VENDIDO"));
        assertThat(state("LIVRE")).isNaN();

        gauge.refresh(() -> Map.of("LIVRE", 7L));
        assertThat(state("LIVRE")).isEqualTo(7);
        assertThat(state("VENDIDO")).isZero();

        assertThatIllegalStateException().isThrownBy(() -> gauge.refresh(() -> {
            throw new IllegalStateException("banco fora");
        }));
        assertThat(state("LIVRE")).isNaN();
    }

    private double total(String name) {
        return registry.get(name).counter().count();
    }

    private double state(String state) {
        return registry.get("assentos").tag("state", state).gauge().value();
    }
}
