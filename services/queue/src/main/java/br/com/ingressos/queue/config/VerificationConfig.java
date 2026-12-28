package br.com.ingressos.queue.config;

import br.com.ingressos.queue.adapter.verification.FakeHumanVerification;
import br.com.ingressos.queue.adapter.verification.TurnstileHumanVerification;
import br.com.ingressos.queue.application.HumanVerification;
import br.com.ingressos.queue.application.HumanVerificationUnavailableException;
import br.com.ingressos.queue.application.HumanVerifier;
import br.com.ingressos.queue.application.QueuePositions;
import br.com.ingressos.queue.application.VerificationSettings;
import br.com.ingressos.telemetry.TracedHttp;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.support.ContextPropagatingTaskDecorator;
import org.springframework.http.client.JdkClientHttpRequestFactory;

/** Quem faz a verificação humana e com que prazos (ADR 7). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TurnstileProperties.class)
class VerificationConfig {

    @Bean
    VerificationSettings verificationSettings(@Value("${queue.human-verification.token-validity}") Duration tokenValidity,
            @Value("${queue.human-verification.abandoned-after}") Duration abandonedAfter) {
        return new VerificationSettings(tokenValidity, abandonedAfter);
    }

    /** Sem fornecedor, ou com o falso fora do perfil dev, o serviço não sobe: a sala ficaria aberta a robôs. */
    @Bean
    HumanVerification humanVerification(@Value("${queue.human-verification.provider}") String provider,
            TurnstileProperties turnstile, TracedHttp http, Clock clock, Environment environment) {
        boolean local = environment.acceptsProfiles(Profiles.of("dev"));
        if (provider.equals("fake") && local) {
            return new FakeHumanVerification();
        }
        if (provider.equals("turnstile")) {
            turnstile.validate(local);
            return turnstile(turnstile, http, clock);
        }
        throw new IllegalArgumentException("Fornecedor da verificação humana inválido: '" + provider
                + "'. Defina HUMAN_VERIFICATION_PROVIDER (na máquina local, use o perfil dev)");
    }

    static TurnstileHumanVerification turnstile(TurnstileProperties properties, TracedHttp http, Clock clock) {
        // HTTP/1.1: no HTTP/2, todas dividiriam uma conexão, que tem teto de pedidos simultâneos.
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.timeout()).build());
        requests.setReadTimeout(properties.timeout());
        TurnstileProperties.Breaker opening = properties.circuitBreaker();
        // Diferente do circuito do PSP, este se fecha sozinho: um teste aqui não cobra ninguém.
        var breaker = CircuitBreaker.of("turnstile", CircuitBreakerConfig.custom()
                .slidingWindow((int) opening.window().toSeconds(), opening.minimumCalls(), SlidingWindowType.TIME_BASED)
                .failureRateThreshold(opening.failurePercentage())
                .recordExceptions(HumanVerificationUnavailableException.class)
                .waitDurationInOpenState(opening.openFor())
                .permittedNumberOfCallsInHalfOpenState(opening.minimumCalls())
                .clock(clock)
                .build());
        return new TurnstileHumanVerification(
                http.toOutsider("cloudflare").baseUrl(properties.url().toString()).requestFactory(requests).build(),
                properties.secretKey(), properties.hostnames(), breaker);
    }

    /** Uma virtual thread por verificação. Ao desligar, espera as que estão no meio. */
    @Bean
    SimpleAsyncTaskExecutor verificationExecutor() {
        var executor = new SimpleAsyncTaskExecutor("verification-");
        executor.setVirtualThreads(true);
        // A verificação aparece no rastro de quem entrou na fila.
        executor.setTaskDecorator(new ContextPropagatingTaskDecorator());
        executor.setTaskTerminationTimeout(5_000);
        return executor;
    }

    @Bean
    HumanVerifier humanVerifier(HumanVerification verification, QueuePositions positions,
            SimpleAsyncTaskExecutor verificationExecutor,
            @Value("${queue.human-verification.max-concurrent}") int maxConcurrent) {
        return new HumanVerifier(verification, positions, verificationExecutor, maxConcurrent);
    }
}
