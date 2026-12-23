package br.com.ingressos.queue.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** A sala nunca abre sem verificação humana: sem fornecedor de verdade, o serviço não sobe. */
class VerificationConfigTest {

    private final VerificationConfig config = new VerificationConfig();

    @Test
    void fakeProviderIsAcceptedOnlyInTheDevProfile() {
        var local = new MockEnvironment();
        local.setActiveProfiles("dev");
        var production = new MockEnvironment();

        var fake = config.humanVerification("fake", local);
        assertThat(fake.isHuman("ana")).isTrue();
        assertThat(fake.isHuman("robot-1")).isFalse();
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.humanVerification("fake", production));
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.humanVerification("", production))
                .withMessageContaining("HUMAN_VERIFICATION_PROVIDER");
    }
}
