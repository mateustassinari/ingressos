package br.com.ingressos.queue.config;

import br.com.ingressos.queue.adapter.security.JwtAdmissionTokens;
import br.com.ingressos.queue.application.AdmissionTokens;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** A chave que assina o token da fila. Se ela falta, a Fila não sobe. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdmissionProperties.class)
class AdmissionConfig {

    private static final Profiles LOCAL = Profiles.of("dev");

    @Bean
    ECKey admissionSigningKey(AdmissionProperties properties, Environment environment) {
        try {
            if (properties.generateKey()) {
                if (!environment.acceptsProfiles(LOCAL)) {
                    throw new IllegalArgumentException("queue.admission.generate-key só vale no perfil dev");
                }
                return new ECKeyGenerator(Curve.P_256).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.ES256)
                        .keyID(UUID.randomUUID().toString()).generate();
            }
            if (properties.signingKey().isBlank()) {
                throw new IllegalArgumentException("Chave do token da fila vazia: defina QUEUE_SIGNING_KEY"
                        + " (na máquina local, use o perfil dev)");
            }
            ECKey key = ECKey.parse(properties.signingKey());
            if (!key.isPrivate() || key.getKeyID() == null || !Curve.P_256.equals(key.getCurve())) {
                throw new IllegalArgumentException(
                        "QUEUE_SIGNING_KEY precisa ser um par de chaves P-256 em formato JWK, com kid");
            }
            return key;
        } catch (ParseException | JOSEException e) {
            // A causa fica de fora: a mensagem dela pode trazer um pedaço da chave.
            throw new IllegalArgumentException("Não foi possível ler QUEUE_SIGNING_KEY");
        }
    }

    /** A chave atual e as antigas que ainda valem, só com a parte pública. */
    @Bean
    JWKSet admissionPublicKeys(AdmissionProperties properties, ECKey admissionSigningKey) {
        List<JWK> keys = new ArrayList<>(List.of(admissionSigningKey.toPublicJWK()));
        if (!properties.retiredKeys().isBlank()) {
            try {
                keys.addAll(JWKSet.parse(properties.retiredKeys()).toPublicJWKSet().getKeys());
            } catch (ParseException e) {
                throw new IllegalArgumentException("Não foi possível ler QUEUE_RETIRED_KEYS");
            }
        }
        return new JWKSet(keys);
    }

    @Bean
    AdmissionTokens admissionTokens(ECKey admissionSigningKey) {
        return new JwtAdmissionTokens(admissionSigningKey);
    }
}
