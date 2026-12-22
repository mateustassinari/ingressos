package br.com.ingressos.principal.identity.config;

import br.com.ingressos.principal.identity.adapter.cpf.FakeCpfVerification;
import br.com.ingressos.principal.identity.adapter.security.CpfCipher;
import br.com.ingressos.principal.identity.adapter.security.JwtAccessTokens;
import br.com.ingressos.principal.identity.application.AccessTokens;
import br.com.ingressos.principal.identity.application.CpfVerification;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Monta as chaves do CPF e do token de login. Chave que falta ou que é do perfil dev impede o principal de subir. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IdentityProperties.class)
class IdentityConfig {

    private static final Profiles LOCAL = Profiles.of("dev");
    /** As chaves do perfil dev estão no repositório e começam assim: em outro ambiente, são recusadas. */
    private static final String LOCAL_KEY_PREFIX = "local-dev";
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

    @Bean
    CpfCipher cpfCipher(IdentityProperties properties, Environment environment) {
        boolean local = environment.acceptsProfiles(LOCAL);
        IdentityProperties.CpfKeys keys = properties.cpf();
        Map<String, byte[]> encryptionKeys = new HashMap<>();
        keys.encryptionKeys().forEach((id, key) -> encryptionKeys.put(id, decode(key, "IDENTITY_CPF_KEY", local)));
        return new CpfCipher(keys.activeKey(), encryptionKeys,
                decode(keys.lookupKey(), "IDENTITY_CPF_LOOKUP_KEY", local));
    }

    @Bean
    CpfVerification cpfVerification(IdentityProperties properties) {
        return new FakeCpfVerification(properties.cpfVerification().available());
    }

    @Bean
    ECKey identitySigningKey(IdentityProperties properties, Environment environment) {
        IdentityProperties.Token token = properties.token();
        try {
            if (token.generateKey()) {
                if (!environment.acceptsProfiles(LOCAL)) {
                    throw new IllegalArgumentException("identity.token.generate-key só vale no perfil dev");
                }
                return new ECKeyGenerator(Curve.P_256).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.ES256)
                        .keyID(UUID.randomUUID().toString()).generate();
            }
            if (token.signingKey().isBlank()) {
                throw new IllegalArgumentException("Chave do token de login vazia: defina IDENTITY_SIGNING_KEY"
                        + " (na máquina local, use o perfil dev)");
            }
            ECKey key = ECKey.parse(token.signingKey());
            if (!key.isPrivate() || key.getKeyID() == null || !Curve.P_256.equals(key.getCurve())) {
                throw new IllegalArgumentException(
                        "IDENTITY_SIGNING_KEY precisa ser um par de chaves P-256 em formato JWK, com kid");
            }
            return key;
        } catch (ParseException | JOSEException e) {
            // A causa fica de fora: a mensagem dela pode trazer um pedaço da chave.
            throw new IllegalArgumentException("Não foi possível ler IDENTITY_SIGNING_KEY");
        }
    }

    /** A chave atual e as antigas que ainda valem, só com a parte pública. */
    @Bean
    JWKSet identityPublicKeys(IdentityProperties properties, ECKey identitySigningKey) {
        List<JWK> keys = new ArrayList<>(List.of(identitySigningKey.toPublicJWK()));
        String retired = properties.token().retiredKeys();
        if (!retired.isBlank()) {
            try {
                JWKSet.parse(retired).toPublicJWKSet().getKeys().forEach(keys::add);
            } catch (ParseException e) {
                throw new IllegalArgumentException("Não foi possível ler IDENTITY_RETIRED_KEYS");
            }
        }
        return new JWKSet(keys);
    }

    @Bean
    AccessTokens accessTokens(ECKey identitySigningKey, IdentityProperties properties, Clock clock) {
        return new JwtAccessTokens(identitySigningKey, properties.token().validity(), clock);
    }

    /**
     * Confere o token de login: assinatura, emissor, destino e validade. O algoritmo é sempre ES256, seja qual
     * for o escrito no token.
     */
    @Bean
    JwtDecoder accessTokenDecoder(JWKSet identityPublicKeys, Clock clock) {
        var processor = new DefaultJWTProcessor<SecurityContext>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.ES256,
                new ImmutableJWKSet<>(identityPublicKeys)));
        // A validade fica com o Spring, que usa o relógio injetado.
        processor.setJWTClaimsSetVerifier((claims, context) -> { });
        var decoder = new NimbusJwtDecoder(processor);
        var timestamps = new JwtTimestampValidator(CLOCK_SKEW);
        timestamps.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
                new JwtIssuerValidator(JwtAccessTokens.ISSUER),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        audience -> audience != null && audience.contains(JwtAccessTokens.AUDIENCE)),
                new JwtClaimValidator<Object>(JwtClaimNames.EXP, expiration -> expiration != null)));
        return decoder;
    }

    private static byte[] decode(String key, String variable, boolean local) {
        if (key.isBlank()) {
            throw new IllegalArgumentException(
                    "Chave do CPF vazia: defina " + variable + " (na máquina local, use o perfil dev)");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(key);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(variable + " não está em Base64");
        }
        if (!local && new String(bytes, StandardCharsets.ISO_8859_1).startsWith(LOCAL_KEY_PREFIX)) {
            throw new IllegalArgumentException(variable + " é a chave do perfil dev, que está no repositório");
        }
        return bytes;
    }
}
