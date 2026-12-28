package br.com.ingressos.queue.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.queue.application.HumanVerification;
import br.com.ingressos.queue.application.HumanVerificationUnavailableException;
import br.com.ingressos.telemetry.TracedHttp;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A queda da Cloudflare, com um servidor HTTP de verdade no lugar dela: timeout, circuito e muita gente junta. */
class TurnstileOutageTest {

    private final TickingClock clock = new TickingClock();
    private final AtomicInteger calls = new AtomicInteger();
    private final CountDownLatch testEnded = new CountDownLatch(1);
    private volatile Mode mode = Mode.UP;
    private volatile CountDownLatch everyoneArrived = new CountDownLatch(0);
    private HttpServer cloudflare;
    private HumanVerification verification;

    private enum Mode { UP, DOWN, FROZEN }

    @BeforeEach
    void start() throws IOException {
        cloudflare = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 500);
        cloudflare.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        cloudflare.createContext("/", exchange -> {
            calls.incrementAndGet();
            everyoneArrived.countDown();
            await(mode == Mode.FROZEN ? testEnded : everyoneArrived);
            byte[] body = "{\"success\": true, \"error-codes\": [], \"hostname\": \"ingressos.example\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(mode == Mode.UP ? 200 : 503, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        cloudflare.start();
        verification = verification(Duration.ofSeconds(5));
    }

    @AfterEach
    void stop() {
        testEnded.countDown();
        cloudflare.stop(0);
    }

    @Test
    void frozenCloudflareIsGivenUpAfterTwoTimeouts() {
        verification = verification(Duration.ofMillis(200));
        mode = Mode.FROZEN;
        long start = System.nanoTime();

        assertUnavailable();

        assertThat(Duration.ofNanos(System.nanoTime() - start))
                .isBetween(Duration.ofMillis(400), Duration.ofSeconds(4));
        assertThat(calls).hasValue(2);
    }

    @Test
    void outageStopsTheCallsForAWhileAndThenTestsAgain() {
        mode = Mode.DOWN;
        for (int person = 0; person < 20; person++) {
            assertUnavailable();
        }
        assertThat(calls).as("para na quinta falha").hasValue(5);

        mode = Mode.UP;
        clock.advance(Duration.ofSeconds(9));
        assertUnavailable();
        assertThat(calls).as("ainda parado").hasValue(5);

        clock.advance(Duration.ofSeconds(2));
        for (int person = 0; person < 20; person++) {
            assertThat(verification.isHuman("token")).isTrue();
        }
        assertThat(calls).hasValue(25);
    }

    @Test
    void outageThatContinuesStopsTheCallsAgain() {
        mode = Mode.DOWN;
        for (int person = 0; person < 20; person++) {
            assertUnavailable();
        }
        clock.advance(Duration.ofSeconds(11));
        for (int person = 0; person < 20; person++) {
            assertUnavailable();
        }

        assertThat(calls).as("5 da queda e 5 do teste").hasValue(10);
    }

    /** As 200 que a Fila deixa rodar juntas chegam mesmo juntas: nenhuma responde antes de a última chegar. */
    @Test
    void twoHundredVerificationsRunTogether() throws Exception {
        int people = 200;
        everyoneArrived = new CountDownLatch(people);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Boolean>> answers = new ArrayList<>();
            for (int person = 0; person < people; person++) {
                answers.add(executor.submit(() -> verification.isHuman("token")));
            }
            for (Future<Boolean> answer : answers) {
                assertThat(answer.get(20, TimeUnit.SECONDS)).isTrue();
            }
        }
        assertThat(calls).hasValue(people);
    }

    private void assertUnavailable() {
        assertThatExceptionOfType(HumanVerificationUnavailableException.class)
                .isThrownBy(() -> verification.isHuman("token"));
    }

    private HumanVerification verification(Duration timeout) {
        return VerificationConfig.turnstile(new TurnstileProperties(
                URI.create("http://localhost:" + cloudflare.getAddress().getPort() + "/siteverify"), "segredo",
                Set.of("ingressos.example"), timeout,
                new TurnstileProperties.Breaker(Duration.ofSeconds(10), 5, 50, Duration.ofSeconds(10))),
                new TracedHttp(ObservationRegistry.NOOP), clock);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class TickingClock extends Clock {

        private Instant now = Instant.parse("2027-01-04T12:00:00Z");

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
