package br.com.ingressos.queue.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import java.time.Duration;
import org.assertj.core.api.ThrowableAssertAlternative;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** As chaves que a Fila aceita ao subir. */
class AdmissionConfigTest {

    private final AdmissionConfig config = new AdmissionConfig();
    private final MockEnvironment production = new MockEnvironment();
    private ECKey key;

    @BeforeEach
    void createKey() throws JOSEException {
        key = new ECKeyGenerator(Curve.P_256).keyID("k1").generate();
    }

    @Test
    void missingKeyIsRefused() {
        assertRefused("").withMessageContaining("QUEUE_SIGNING_KEY");
    }

    @Test
    void keyIsGeneratedOnlyInTheDevProfile() {
        var generated = new AdmissionProperties(Duration.ofMinutes(10), "", "", true);
        var local = new MockEnvironment();
        local.setActiveProfiles("dev");

        assertThat(config.admissionSigningKey(generated, local).isPrivate()).isTrue();
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.admissionSigningKey(generated, production));
    }

    /** A mensagem de erro vai para o log: não pode levar a chave junto. */
    @Test
    void unusableKeyIsRefusedWithoutShowingIt() throws JOSEException {
        assertRefused("{\"segredo").withNoCause().withMessageNotContaining("segredo");
        assertRefused(key.toPublicJWK().toJSONString());
        assertRefused(new ECKeyGenerator(Curve.P_256).generate().toJSONString());
        assertRefused(new ECKeyGenerator(Curve.P_384).keyID("k1").generate().toJSONString());
    }

    @Test
    void retiredKeysArePublishedWithTheCurrentOneAndWithoutThePrivatePart() throws JOSEException {
        ECKey old = new ECKeyGenerator(Curve.P_256).keyID("k0").generate();
        var properties = new AdmissionProperties(Duration.ofMinutes(10), key.toJSONString(),
                new JWKSet(old).toString(false), false);

        JWKSet published = config.admissionPublicKeys(properties, config.admissionSigningKey(properties, production));

        assertThat(published.getKeys()).extracting(JWK::getKeyID).containsExactly("k1", "k0");
        assertThat(published.getKeys()).noneMatch(JWK::isPrivate);
        assertThat(properties.toString()).doesNotContain(key.getD().toString(), old.getD().toString());
    }

    private ThrowableAssertAlternative<IllegalArgumentException> assertRefused(String signingKey) {
        var properties = new AdmissionProperties(Duration.ofMinutes(10), signingKey, "", false);
        return assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.admissionSigningKey(properties, production));
    }
}
