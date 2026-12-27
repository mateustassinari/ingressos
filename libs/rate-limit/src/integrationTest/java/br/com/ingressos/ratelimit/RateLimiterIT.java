package br.com.ingressos.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.testing.Containers;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;

/** A contagem num Redis de verdade, inclusive com ele parado. */
class RateLimiterIT {

    private static final GenericContainer<?> REDIS = Containers.redis();
    private static LettuceConnectionFactory connection;
    private static StringRedisTemplate redis;

    private final RateLimit rule = new RateLimit("test", 3, Duration.ofMinutes(1));
    private final TickingClock clock = new TickingClock();
    private final RateLimiter limiter = new RateLimiter(redis, "test", clock);
    private final String ana = "ana-" + UUID.randomUUID();

    @BeforeAll
    static void connect() {
        REDIS.start();
        connection = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getFirstMappedPort()),
                LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(2)).build());
        connection.afterPropertiesSet();
        connection.start();
        redis = new StringRedisTemplate(connection);
    }

    @AfterAll
    static void disconnect() {
        connection.destroy();
        REDIS.stop();
    }

    @Test
    void refusesFromTheLimitOnAndSaysHowLongToWait() {
        times(3);

        assertThatExceptionOfType(TooManyRequestsException.class).isThrownBy(() -> limiter.count(rule, ana))
                .satisfies(e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(429);
                    assertThat(Long.parseLong(String.valueOf(e.getHeaders().getFirst("Retry-After")))).isBetween(55L, 60L);
                });
        assertThatCode(() -> limiter.count(rule, "davi-" + ana)).as("outra pessoa").doesNotThrowAnyException();
        assertThatCode(() -> limiter.count(new RateLimit("other", 3, Duration.ofMinutes(1)), ana)).as("outra regra")
                .doesNotThrowAnyException();
    }

    /** Insistir não estica a espera: o prazo é o do primeiro pedido. */
    @Test
    void countStartsOverWhenTheWindowEnds() throws Exception {
        var quick = new RateLimit("quick", 1, Duration.ofMillis(800));
        limiter.count(quick, ana);
        for (int i = 0; i < 4; i++) {
            assertThatExceptionOfType(TooManyRequestsException.class).isThrownBy(() -> limiter.count(quick, ana));
            TimeUnit.MILLISECONDS.sleep(100);
        }
        TimeUnit.MILLISECONDS.sleep(500);

        assertThatCode(() -> limiter.count(quick, ana)).doesNotThrowAnyException();
    }

    @Test
    void simultaneousRequestsAreCountedExactly() throws Exception {
        var many = new RateLimit("many", 20, Duration.ofMinutes(1));
        var start = new CyclicBarrier(100);
        List<Future<Boolean>> results = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 100; i++) {
                results.add(executor.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    try {
                        limiter.count(many, ana);
                        return true;
                    } catch (TooManyRequestsException e) {
                        return false;
                    }
                }));
            }
        }
        int allowed = 0;
        for (var result : results) {
            allowed += result.get() ? 1 : 0;
        }
        assertThat(allowed).isEqualTo(20);
    }

    @Test
    void givenBackRequestDoesNotCount() {
        times(3);
        limiter.giveBack(rule, ana);

        times(1);
        assertThatExceptionOfType(TooManyRequestsException.class).isThrownBy(() -> limiter.count(rule, ana));
    }

    /** Devolver o que já venceu não pode dar crédito, nem criar uma contagem que nunca zera. */
    @Test
    void givingBackWithoutACountLeavesNothingBehind() {
        limiter.giveBack(rule, ana);
        limiter.giveBack(rule, ana);

        times(3);
        assertThatExceptionOfType(TooManyRequestsException.class).isThrownBy(() -> limiter.count(rule, ana));
        assertThat(redis.keys("rate-limit:test:*")).allSatisfy(key -> assertThat(redis.getExpire(key)).isPositive());
    }

    @Test
    void resetStartsOver() {
        times(3);
        limiter.reset(rule, ana);

        times(3);
    }

    @Test
    void whoAsksIsNotReadableInRedis() {
        times(1);

        assertThat(redis.keys("*")).isNotEmpty().noneMatch(key -> key.contains("ana"));
    }

    /** Uma queda não barra ninguém nem segura os pedidos: só um por segundo espera a resposta do Redis. */
    @Test
    void withRedisDownEverythingPassesQuicklyUntilItComesBack() {
        times(3);
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            long start = System.nanoTime();
            for (int i = 0; i < 200; i++) {
                limiter.count(rule, ana);
            }
            limiter.giveBack(rule, ana);
            limiter.reset(rule, ana);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).as("uma espera só").isLessThan(Duration.ofSeconds(4));
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
        clock.advance(Duration.ofSeconds(1));

        assertThatExceptionOfType(TooManyRequestsException.class).isThrownBy(() -> times(5));
    }

    private void times(int count) {
        for (int i = 0; i < count; i++) {
            limiter.count(rule, ana);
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
