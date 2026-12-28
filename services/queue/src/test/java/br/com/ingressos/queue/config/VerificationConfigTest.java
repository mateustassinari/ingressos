package br.com.ingressos.queue.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.queue.adapter.verification.TurnstileHumanVerification;
import br.com.ingressos.telemetry.TracedHttp;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** A sala nunca abre sem verificação humana: sem fornecedor de verdade, o serviço não sobe. */
class VerificationConfigTest {

    private static final Clock CLOCK = Clock.systemUTC();
    private static final TracedHttp HTTP = new TracedHttp(ObservationRegistry.NOOP);
    private static final TurnstileProperties NOTHING_SET = turnstile("", Set.of());

    private final VerificationConfig config = new VerificationConfig();

    @Test
    void fakeProviderIsAcceptedOnlyInTheDevProfile() {
        var local = new MockEnvironment();
        local.setActiveProfiles("dev");
        var production = new MockEnvironment();

        var fake = config.humanVerification("fake", NOTHING_SET, HTTP, CLOCK, local);
        assertThat(fake.isHuman("ana")).isTrue();
        assertThat(fake.isHuman("robot-1")).isFalse();
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.humanVerification("fake", NOTHING_SET, HTTP, CLOCK, production));
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.humanVerification("", NOTHING_SET, HTTP, CLOCK, production))
                .withMessageContaining("HUMAN_VERIFICATION_PROVIDER");
    }

    @Test
    void turnstileNeedsTheSecretAndTheHostnames() {
        var production = new MockEnvironment();

        assertThat(config.humanVerification("turnstile", turnstile("segredo", Set.of("ingressos.example")), HTTP, CLOCK, production))
                .isInstanceOf(TurnstileHumanVerification.class);
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.humanVerification("turnstile", turnstile(" ", Set.of("ingressos.example")), HTTP, CLOCK,
                        production))
                .withMessageContaining("TURNSTILE_SECRET_KEY");
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.humanVerification("turnstile", turnstile("segredo", Set.of()), HTTP, CLOCK, production))
                .withMessageContaining("TURNSTILE_HOSTNAMES");
    }

    /** A chave de teste da Cloudflare aprova qualquer token: em produção, a sala ficaria aberta a robôs. */
    @Test
    void cloudflareTestKeyIsAcceptedOnlyInTheDevProfile() {
        var local = new MockEnvironment();
        local.setActiveProfiles("dev");
        var testKey = turnstile("1x0000000000000000000000000000000AA", Set.of("example.com"));

        assertThat(config.humanVerification("turnstile", testKey, HTTP, CLOCK, local))
                .isInstanceOf(TurnstileHumanVerification.class);
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.humanVerification("turnstile", testKey, HTTP, CLOCK, new MockEnvironment()))
                .withMessageContaining("chave de teste");
    }

    @Test
    void secretDoesNotAppearInTheText() {
        assertThat(turnstile("segredo", Set.of("ingressos.example")).toString()).doesNotContain("segredo");
    }

    private static TurnstileProperties turnstile(String secret, Set<String> hostnames) {
        return new TurnstileProperties(URI.create("http://localhost/siteverify"), secret, hostnames, Duration.ofSeconds(2),
                new TurnstileProperties.Breaker(Duration.ofSeconds(10), 5, 50, Duration.ofSeconds(10)));
    }
}
