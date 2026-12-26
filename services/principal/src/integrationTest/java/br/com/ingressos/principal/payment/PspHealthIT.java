package br.com.ingressos.principal.payment;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.PrincipalIntegrationTest;
import br.com.ingressos.principal.payment.application.PaymentEventPublisher;
import br.com.ingressos.principal.payment.application.PspCircuit;
import br.com.ingressos.principal.payment.application.PspHealth;
import br.com.ingressos.principal.payment.application.PspHealthMonitor;
import br.com.ingressos.principal.payment.domain.PspHealthChanged;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** A queda e a volta do PSP, com o banco e o outbox de verdade. O circuito é falso: o de verdade tem teste próprio. */
@PrincipalIntegrationTest
class PspHealthIT {

    @Autowired
    private PspHealth health;

    @Autowired
    private PaymentEventPublisher events;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    private final TickingClock clock = new TickingClock();
    private final FakeCircuit circuit = new FakeCircuit();
    private PspHealthMonitor monitor;

    @BeforeEach
    @AfterEach
    void pspIsUp() {
        jdbc.sql("UPDATE payment.psp_health SET available = true").update();
        jdbc.sql("DELETE FROM messaging.outbox WHERE topic = 'payment.events'").update();
        monitor = monitor(circuit);
    }

    @Test
    void outageIsAnnouncedOnce() {
        monitor.check();
        assertThat(announced()).as("circuito fechado").isEmpty();

        circuit.open();
        monitor.check();
        monitor.check();

        assertThat(announced()).containsExactly(false);
        assertThat(health.isAvailable()).isFalse();
    }

    @Test
    void threeGoodAnswersInARowBringItBack() {
        circuit.open();
        probe(false);
        probe(true);
        probe(true);
        probe(false);
        probe(true);
        probe(true);
        assertThat(circuit.isOpen()).as("duas seguidas não bastam").isTrue();

        probe(true);

        assertThat(circuit.isOpen()).isFalse();
        assertThat(announced()).containsExactly(false, true);
        assertThat(health.isAvailable()).isTrue();
    }

    @Test
    void pspIsProbedAtTheInterval() {
        circuit.open();
        for (int second = 0; second < 20; second++) {
            monitor.check();
            clock.advance(Duration.ofSeconds(1));
        }

        assertThat(circuit.probes).isEqualTo(4);
    }

    /** Sem isso, um principal que reinicia durante a queda nunca avisaria a volta, e a fila ficaria parada. */
    @Test
    void instanceThatRestartsDuringTheOutageKeepsProbing() {
        circuit.open();
        monitor.check();

        var fresh = new FakeCircuit();
        monitor = monitor(fresh);
        fresh.up = true;
        monitor.check();
        assertThat(fresh.isOpen()).as("nasce aberto, sem gastar cobranças para descobrir").isTrue();
        clock.advance(Duration.ofSeconds(5));
        monitor.check();
        clock.advance(Duration.ofSeconds(5));
        monitor.check();

        assertThat(fresh.isOpen()).isFalse();
        assertThat(announced()).containsExactly(false, true);
    }

    /** Duas instâncias do principal: um aviso de queda, um de volta, e as duas voltam a cobrar. */
    @Test
    void instancesShareTheOutage() {
        var otherCircuit = new FakeCircuit();
        PspHealthMonitor other = monitor(otherCircuit);
        circuit.open();
        monitor.check();
        other.check();
        assertThat(otherCircuit.isOpen()).isTrue();
        clock.advance(Duration.ofSeconds(5));

        probe(true);
        probe(true);
        probe(true);
        other.check();

        assertThat(circuit.isOpen()).isFalse();
        assertThat(otherCircuit.isOpen()).isFalse();
        assertThat(announced()).containsExactly(false, true);

        // Uma queda nova é uma queda nova.
        otherCircuit.open();
        other.check();
        assertThat(announced()).containsExactly(false, true, false);
    }

    @Test
    void eventMatchesTheContract() throws IOException {
        transactions.executeWithoutResult(status ->
                events.publish(new PspHealthChanged(false, Instant.parse("2027-02-01T12:00:00Z"))));

        String payload = jdbc.sql("""
                SELECT payload FROM messaging.outbox WHERE topic = 'payment.events' AND message_key = 'psp'
                  AND event_type = 'PspHealthChanged' AND event_version = 1
                """).query(String.class).single();
        try (InputStream contract = getClass().getResourceAsStream("/contracts/psp-health-changed.v1.json")) {
            assertThat(contract).as("arquivo de contrato em libs/testing").isNotNull();
            assertThat(json.readTree(payload)).isEqualTo(json.readTree(contract));
        }
    }

    private void probe(boolean up) {
        circuit.up = up;
        monitor.check();
        clock.advance(Duration.ofSeconds(5));
    }

    private PspHealthMonitor monitor(PspCircuit circuit) {
        return new PspHealthMonitor(circuit, health, events, transactions, clock,
                new PspHealthMonitor.Probing(Duration.ofSeconds(5), 3));
    }

    /** O que foi avisado, em ordem: false é queda, true é volta. */
    private List<Boolean> announced() {
        return jdbc.sql("SELECT payload FROM messaging.outbox WHERE topic = 'payment.events' ORDER BY position")
                .query(String.class).list().stream()
                .map(payload -> json.readTree(payload).get("available").asBoolean()).toList();
    }

    private static final class FakeCircuit implements PspCircuit {

        private boolean open;
        private boolean up;
        private int probes;

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void open() {
            open = true;
        }

        @Override
        public void close() {
            open = false;
        }

        @Override
        public boolean probe() {
            probes++;
            return up;
        }
    }

    private static final class TickingClock extends Clock {

        private Instant now = Instant.parse("2027-02-01T12:00:00Z");

        void advance(Duration time) {
            now = now.plus(time);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
