package br.com.ingressos.principal.payment.adapter.psp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.principal.payment.application.PspClient;
import br.com.ingressos.principal.payment.application.PspUnavailableException;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

/** Quando o circuito abre. Abre com metade de falhas em 10 segundos, com pelo menos 5 chamadas. */
class CircuitBreakerPspClientTest {

    private final FakePsp psp = new FakePsp();
    private final TickingClock clock = new TickingClock();
    private final CircuitBreakerPspClient client = new CircuitBreakerPspClient(psp, () -> !psp.failing(),
            new CircuitBreakerPspClient.Opening(Duration.ofSeconds(10), 5, 50), clock);

    @Test
    void halfOfTheCallsFailingOpensTheCircuit() {
        charge(3, null);
        charge(2, new PspUnavailableException("timeout", null));
        assertThat(client.isOpen()).as("2 falhas em 5").isFalse();

        charge(1, new PspUnavailableException("timeout", null));

        assertThat(client.isOpen()).as("3 falhas em 6").isTrue();
    }

    @Test
    void fewFailuresDoNotOpen() {
        charge(4, new PspUnavailableException("timeout", null));

        assertThat(client.isOpen()).isFalse();
    }

    @Test
    void oldFailuresAreForgotten() {
        charge(4, new PspUnavailableException("timeout", null));
        clock.advance(Duration.ofSeconds(11));
        charge(4, new PspUnavailableException("timeout", null));

        assertThat(client.isOpen()).isFalse();
    }

    /** O PSP respondeu, e a resposta fala daquele pedido: ele está no ar. */
    @ParameterizedTest
    @ValueSource(ints = {400, 404, 409, 422})
    void answersAboutTheRequestAreNotFailures(int status) {
        charge(10, answer(status));

        assertThat(client.isOpen()).isFalse();
    }

    /** Senha recusada ou limite estourado atinge todo mundo: para o comprador, é o mesmo que estar fora do ar. */
    @ParameterizedTest
    @ValueSource(ints = {401, 403, 429})
    void answersThatAffectEveryoneAreFailures(int status) {
        charge(5, answer(status));

        assertThat(client.isOpen()).isTrue();
    }

    @Test
    void openCircuitDoesNotCallThePspAndDoesNotCloseByItself() {
        charge(5, new PspUnavailableException("timeout", null));
        int before = psp.calls;
        clock.advance(Duration.ofDays(1));

        charge(3, null);
        assertThatExceptionOfType(PspUnavailableException.class).isThrownBy(() -> client.find("ch_1"));
        assertThatExceptionOfType(PspUnavailableException.class).isThrownBy(() -> client.refund("k", "ch_1", 100));

        assertThat(psp.calls).isEqualTo(before);
        assertThat(client.probe()).as("o teste passa mesmo com o circuito aberto").isTrue();
        assertThat(client.isOpen()).isTrue();
    }

    @Test
    void closedAgainItStartsCountingFromZero() {
        charge(5, new PspUnavailableException("timeout", null));
        client.close();
        charge(4, new PspUnavailableException("timeout", null));

        assertThat(client.isOpen()).isFalse();
        client.open();
        client.open();
        assertThat(client.isOpen()).isTrue();
    }

    private void charge(int times, @Nullable RuntimeException failure) {
        psp.failure = failure;
        for (int i = 0; i < times; i++) {
            try {
                client.charge("k", UUID.randomUUID(), 100);
            } catch (PspUnavailableException e) {
                // O que importa aqui é o circuito.
            }
        }
        psp.failure = null;
    }

    private static PspUnavailableException answer(int status) {
        return new PspUnavailableException("resposta " + status, HttpClientErrorException.create(
                HttpStatus.valueOf(status), "", new HttpHeaders(), new byte[0], StandardCharsets.UTF_8));
    }

    private static final class FakePsp implements PspClient {

        private @Nullable RuntimeException failure;
        private int calls;

        boolean failing() {
            return failure != null;
        }

        private PspCharge answer() {
            calls++;
            if (failure != null) {
                throw failure;
            }
            return new PspCharge("ch_1", PspPaymentStatus.APPROVED);
        }

        @Override
        public PspCharge charge(String idempotencyKey, UUID orderId, long amountCents) {
            return answer();
        }

        @Override
        public PspCharge find(String paymentId) {
            return answer();
        }

        @Override
        public void refund(String idempotencyKey, String paymentId, long amountCents) {
            answer();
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
