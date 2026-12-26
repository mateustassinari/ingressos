package br.com.ingressos.inventory.config;

import br.com.ingressos.inventory.adapter.queue.JwtAdmissionTokenVerifier;
import br.com.ingressos.inventory.application.AdmissionTokenVerifier;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWKMatcher;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Como o token da fila é conferido: com uma cópia das chaves públicas da Fila, sem chamá-la a cada reserva (ADR 14). */
@Configuration(proxyBeanMethods = false)
class AdmissionConfig {

    private static final Logger log = LoggerFactory.getLogger(AdmissionConfig.class);

    /** Folga para relógios desalinhados entre servidores. */
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);
    private static final Duration KEYS_VALIDITY = Duration.ofMinutes(5);
    private static final Duration REFRESH_TIMEOUT = Duration.ofSeconds(5);
    /** A cópia é renovada este tempo antes de vencer, em segundo plano. */
    private static final Duration REFRESH_AHEAD = Duration.ofMinutes(1);
    /** Com a Fila fora do ar, a última cópia vale por mais este tempo. Um token dura bem menos. */
    private static final Duration OUTAGE_TOLERANCE = Duration.ofHours(4);

    /** As chaves públicas da Fila, em memória. Uma chave desconhecida provoca uma busca, com limite de ritmo. */
    @Bean
    JWKSource<SecurityContext> queueKeys(@Value("${inventory.queue.keys-url}") URI url) throws IOException {
        return JWKSourceBuilder.<SecurityContext>create(url.toURL())
                .cache(KEYS_VALIDITY.toMillis(), REFRESH_TIMEOUT.toMillis())
                .refreshAheadCache(REFRESH_AHEAD.toMillis(), true)
                .outageTolerant(OUTAGE_TOLERANCE.toMillis())
                .retrying(true)
                .build();
    }

    /** Assinatura, emissor, destino e validade. O algoritmo é sempre ES256, seja qual for o escrito no token. */
    @Bean
    JwtDecoder admissionTokenDecoder(JWKSource<SecurityContext> queueKeys, Clock clock) {
        var processor = new DefaultJWTProcessor<SecurityContext>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.ES256, queueKeys));
        // A validade fica com o Spring, que usa o relógio injetado.
        processor.setJWTClaimsSetVerifier((claims, context) -> { });
        var decoder = new NimbusJwtDecoder(processor);
        var timestamps = new JwtTimestampValidator(CLOCK_SKEW);
        timestamps.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
                new JwtIssuerValidator(JwtAdmissionTokenVerifier.ISSUER),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        audience -> audience != null && audience.contains(JwtAdmissionTokenVerifier.AUDIENCE)),
                new JwtClaimValidator<Object>(JwtClaimNames.EXP, expiration -> expiration != null)));
        return decoder;
    }

    @Bean
    AdmissionTokenVerifier admissionTokenVerifier(JwtDecoder admissionTokenDecoder) {
        return new JwtAdmissionTokenVerifier(admissionTokenDecoder);
    }

    /** Busca as chaves ao subir, para a primeira reserva não esperar por isso. Se a Fila está fora, tenta depois. */
    @Bean
    ApplicationListener<ApplicationReadyEvent> queueKeysWarmUp(JWKSource<SecurityContext> queueKeys) {
        return ready -> {
            try {
                queueKeys.get(new JWKSelector(new JWKMatcher.Builder().build()), null);
            } catch (KeySourceException e) {
                log.warn("As chaves da Fila não vieram; serão buscadas de novo na próxima reserva: {}", e.getMessage());
            }
        };
    }
}
