package br.com.ingressos.principal.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.principal.identity.adapter.security.JwtAccessTokens;
import br.com.ingressos.principal.identity.application.AccessTokens;
import br.com.ingressos.principal.identity.domain.AccountId;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/** As chaves que o serviço aceita ao subir, e quais tokens de login ele aceita depois. */
class IdentityConfigTest {

    private static final Instant NOW = Instant.parse("2027-01-10T12:00:00Z");
    private static final String GOOD_KEY = base64("chave-de-teste-com-exatos-32-byt");
    private static final String LOCAL_KEY = base64("local-dev-cpf-encryption-key-032");

    private final IdentityConfig config = new IdentityConfig();
    private final MockEnvironment production = new MockEnvironment();
    private final MockEnvironment local = new MockEnvironment();
    private final AccountId account = AccountId.random();
    private ECKey key;

    @BeforeEach
    void createKey() throws JOSEException {
        local.setActiveProfiles("dev");
        key = new ECKeyGenerator(Curve.P_256).keyID("k1").generate();
    }

    @Test
    void localKeysAreRefusedOutsideTheDevProfile() {
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.cpfCipher(properties(LOCAL_KEY, GOOD_KEY, "", false), production))
                .withMessageContaining("perfil dev");
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.cpfCipher(properties(GOOD_KEY, LOCAL_KEY, "", false), production))
                .withMessageContaining("IDENTITY_CPF_LOOKUP_KEY");
        assertThat(config.cpfCipher(properties(LOCAL_KEY, LOCAL_KEY, "", true), local)).isNotNull();
        assertThat(config.cpfCipher(properties(GOOD_KEY, GOOD_KEY, "", false), production)).isNotNull();
    }

    @Test
    void missingKeysAreRefused() {
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.cpfCipher(properties("", GOOD_KEY, "", false), production))
                .withMessageContaining("IDENTITY_CPF_KEY");
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.identitySigningKey(properties(GOOD_KEY, GOOD_KEY, "", false), production))
                .withMessageContaining("IDENTITY_SIGNING_KEY");
    }

    @Test
    void keyIsGeneratedOnlyInTheDevProfile() {
        var generated = properties(GOOD_KEY, GOOD_KEY, "", true);

        assertThat(config.identitySigningKey(generated, local).isPrivate()).isTrue();
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.identitySigningKey(generated, production));
    }

    /** A mensagem de erro vai para o log: não pode levar a chave junto. */
    @Test
    void unreadableOrPublicSigningKeyIsRefusedWithoutShowingIt() {
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> config.identitySigningKey(properties(GOOD_KEY, GOOD_KEY, "{\"segredo", false),
                        production))
                .withNoCause().withMessageNotContaining("segredo");
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> config.identitySigningKey(
                properties(GOOD_KEY, GOOD_KEY, key.toPublicJWK().toJSONString(), false), production));
    }

    @Test
    void issuedTokenCarriesOnlyTheAccountIdAndLastsOneHour() throws Exception {
        AccessTokens.AccessToken token = tokens(key).issue(account);

        Jwt jwt = decoder(NOW, "").decode(token.value());

        assertThat(jwt.getSubject()).isEqualTo(account.value().toString());
        assertThat(token.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
        assertThat(jwt.getClaims()).containsOnlyKeys("iss", "aud", "sub", "jti", "iat", "exp");
        assertThat(token.toString()).doesNotContain(token.value());
    }

    @Test
    void expiredTokenIsRefused() {
        String token = tokens(key).issue(account).value();

        assertThat(decoder(NOW.plus(Duration.ofMinutes(60)), "").decode(token)).isNotNull();
        assertRefused(decoder(NOW.plus(Duration.ofMinutes(61)), ""), token);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRefused() throws JOSEException {
        ECKey other = new ECKeyGenerator(Curve.P_256).keyID("k1").generate();

        assertRefused(decoder(NOW, ""), tokens(other).issue(account).value());
    }

    /** O token da fila, com outro emissor ou outro destino, não serve como login. */
    @Test
    void tokenWithAnotherIssuerAudienceOrWithoutExpirationIsRefused() throws JOSEException {
        assertThat(decoder(NOW, "").decode(signed(claims().build()))).isNotNull();
        assertRefused(decoder(NOW, ""), signed(claims().issuer("ingressos-queue").build()));
        assertRefused(decoder(NOW, ""), signed(claims().audience("ingressos-inventory").build()));
        assertRefused(decoder(NOW, ""), signed(claims().expirationTime(null).build()));
    }

    /** Ataque conhecido: usar a chave pública, que todos têm, como segredo de um HMAC. */
    @Test
    void algorithmWrittenInTheTokenIsNotTrusted() throws JOSEException {
        var hmac = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("k1").build(), claims().build());
        hmac.sign(new MACSigner(key.toPublicJWK().toJSONString().getBytes(StandardCharsets.UTF_8)));

        assertRefused(decoder(NOW, ""), hmac.serialize());
    }

    /** Na troca de chave, o token assinado com a antiga vale enquanto ela estiver na lista. */
    @Test
    void retiredKeyStillVerifies() throws JOSEException {
        ECKey old = new ECKeyGenerator(Curve.P_256).keyID("k0").generate();
        String token = tokens(old).issue(account).value();

        assertRefused(decoder(NOW, ""), token);
        assertThat(decoder(NOW, new JWKSet(old.toPublicJWK()).toString()).decode(token)).isNotNull();
    }

    @Test
    void propertiesDoNotShowTheKeys() {
        assertThat(properties(GOOD_KEY, GOOD_KEY, key.toJSONString(), false).toString())
                .doesNotContain(GOOD_KEY, key.getD().toString());
    }

    private static void assertRefused(JwtDecoder decoder, String token) {
        assertThatExceptionOfType(JwtException.class).isThrownBy(() -> decoder.decode(token));
    }

    private JwtDecoder decoder(Instant now, String retired) {
        var properties = properties(GOOD_KEY, GOOD_KEY, key.toJSONString(), false, retired);
        return config.accessTokenDecoder(config.identityPublicKeys(properties, key), Clock.fixed(now, ZoneOffset.UTC));
    }

    private static AccessTokens tokens(ECKey signingKey) {
        return new JwtAccessTokens(signingKey, Duration.ofHours(1), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer(JwtAccessTokens.ISSUER).audience(JwtAccessTokens.AUDIENCE)
                .subject(account.value().toString()).issueTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plusSeconds(60)));
    }

    private String signed(JWTClaimsSet claims) throws JOSEException {
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID("k1").build(), claims);
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    private static IdentityProperties properties(String cpfKey, String lookupKey, String signingKey, boolean generate) {
        return properties(cpfKey, lookupKey, signingKey, generate, "");
    }

    private static IdentityProperties properties(String cpfKey, String lookupKey, String signingKey, boolean generate,
            String retired) {
        return new IdentityProperties(new IdentityProperties.CpfKeys("k1", Map.of("k1", cpfKey), lookupKey),
                new IdentityProperties.Verification(true),
                new IdentityProperties.Token(Duration.ofHours(1), signingKey, retired, generate));
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.US_ASCII));
    }
}
