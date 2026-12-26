package br.com.ingressos.principal.payment.application;

import br.com.ingressos.principal.payment.domain.PspHealthChanged;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Avisa os outros serviços quando o PSP cai e descobre quando ele volta (ADR 10).
 *
 * <p>Quem percebe a queda é o circuit breaker, pelas cobranças que falham. A volta não pode depender disso: com a fila
 * parada, pode não haver ninguém pagando. Por isso, com o circuito aberto, o PSP é testado de tempos em tempos.
 *
 * <p>O circuito é de cada instância; a situação, no banco, é de todas. A cada rodada, uma segue a outra.
 */
public class PspHealthMonitor {

    private static final Logger log = LoggerFactory.getLogger(PspHealthMonitor.class);

    /**
     * Como a volta é testada.
     *
     * @param interval de quanto em quanto tempo testar
     * @param successes quantas respostas boas seguidas confirmam a volta
     */
    public record Probing(Duration interval, int successes) {

        public Probing {
            if (interval.isNegative() || successes < 1) {
                throw new IllegalArgumentException("O teste do PSP precisa de um intervalo e de ao menos uma resposta");
            }
        }
    }

    private final PspCircuit circuit;
    private final PspHealth health;
    private final PaymentEventPublisher events;
    private final TransactionOperations transactions;
    private final Clock clock;
    private final Probing probing;

    /** Se a queda que abriu este circuito já está no banco. */
    private boolean outageKnown;
    private int successes;
    private @Nullable Instant lastProbe;

    public PspHealthMonitor(PspCircuit circuit, PspHealth health, PaymentEventPublisher events,
            TransactionOperations transactions, Clock clock, Probing probing) {
        this.circuit = circuit;
        this.health = health;
        this.events = events;
        this.transactions = transactions;
        this.clock = clock;
        this.probing = probing;
    }

    /** Uma rodada. Se o banco falhar no meio, a próxima recomeça de onde esta parou. */
    public synchronized void check() {
        boolean available = health.isAvailable();
        if (!circuit.isOpen() && available) {
            return;
        }
        if (circuit.isOpen() && available && outageKnown) {
            // Outra instância já viu o PSP voltar.
            backToNormal();
            return;
        }
        if (!outageKnown) {
            // Aberto aqui e ainda não gravado, ou gravado antes de esta instância subir: vale para os dois lados.
            change(false);
            circuit.open();
            outageKnown = true;
        }
        Instant now = clock.instant();
        if (lastProbe != null && now.isBefore(lastProbe.plus(probing.interval()))) {
            return;
        }
        lastProbe = now;
        successes = circuit.probe() ? successes + 1 : 0;
        if (successes >= probing.successes()) {
            change(true);
            backToNormal();
        }
    }

    private void backToNormal() {
        circuit.close();
        outageKnown = false;
        successes = 0;
        lastProbe = null;
    }

    /** A situação e o evento são gravados juntos, e só por uma instância. */
    private void change(boolean available) {
        transactions.executeWithoutResult(status -> {
            Instant now = clock.instant();
            if (health.change(available, now)) {
                events.publish(new PspHealthChanged(available, now));
                if (available) {
                    log.info("O PSP voltou; a fila pode chamar pessoas de novo");
                } else {
                    log.warn("O PSP está fora do ar; a fila vai parar de chamar pessoas");
                }
            }
        });
    }
}
