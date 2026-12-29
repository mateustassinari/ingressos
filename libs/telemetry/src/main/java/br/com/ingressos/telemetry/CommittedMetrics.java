package br.com.ingressos.telemetry;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Conta o que de fato aconteceu (ADR 15): dentro de uma transação, só depois que o banco confirma. O que foi desfeito
 * não entra, e os números da tela batem com os do banco.
 *
 * <p>Cada contagem começa em zero assim que é criada: crie-as quando o serviço liga, e não na primeira vez que forem
 * usadas. Uma série que já nasce com valor perde esse começo nas contas do Prometheus.
 */
public final class CommittedMetrics {

    private final MeterRegistry registry;

    public CommittedMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** @param tags pares de nome e valor, com poucos valores possíveis; nunca um id */
    public Count count(String name, String... tags) {
        return new Count(Counter.builder(name).tags(tags).register(registry));
    }

    /** @param tags pares de nome e valor, com poucos valores possíveis; nunca um id */
    public Durations durations(String name, String... tags) {
        return new Durations(Timer.builder(name).tags(tags).register(registry));
    }

    /** Quantas vezes algo aconteceu. */
    public static final class Count {

        private final Counter counter;

        private Count(Counter counter) {
            this.counter = counter;
        }

        public void add() {
            add(1);
        }

        public void add(int amount) {
            afterCommit(() -> counter.increment(amount));
        }
    }

    /** Quantas vezes algo aconteceu e quanto demorou. */
    public static final class Durations {

        private final Timer timer;

        private Durations(Timer timer) {
            this.timer = timer;
        }

        public void record(Duration duration) {
            afterCommit(() -> timer.record(duration));
        }
    }

    private static void afterCommit(Runnable count) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            count.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                count.run();
            }
        });
    }
}
