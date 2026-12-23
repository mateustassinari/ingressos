package br.com.ingressos.queue.config;

import br.com.ingressos.queue.adapter.verification.FakeHumanVerification;
import br.com.ingressos.queue.application.HumanVerification;
import br.com.ingressos.queue.application.HumanVerifier;
import br.com.ingressos.queue.application.QueuePositions;
import br.com.ingressos.queue.application.VerificationSettings;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/** Quem faz a verificação humana e com que prazos (ADR 7). */
@Configuration(proxyBeanMethods = false)
class VerificationConfig {

    @Bean
    VerificationSettings verificationSettings(@Value("${queue.human-verification.token-validity}") Duration tokenValidity,
            @Value("${queue.human-verification.abandoned-after}") Duration abandonedAfter) {
        return new VerificationSettings(tokenValidity, abandonedAfter);
    }

    /** Sem fornecedor, ou com o falso fora do perfil dev, o serviço não sobe: a sala ficaria aberta a robôs. */
    @Bean
    HumanVerification humanVerification(@Value("${queue.human-verification.provider}") String provider,
            Environment environment) {
        if (provider.equals("fake") && environment.acceptsProfiles(Profiles.of("dev"))) {
            return new FakeHumanVerification();
        }
        throw new IllegalArgumentException("Fornecedor da verificação humana inválido: '" + provider
                + "'. Defina HUMAN_VERIFICATION_PROVIDER (na máquina local, use o perfil dev)");
    }

    /** Uma virtual thread por verificação. Ao desligar, espera as que estão no meio. */
    @Bean
    SimpleAsyncTaskExecutor verificationExecutor() {
        var executor = new SimpleAsyncTaskExecutor("verification-");
        executor.setVirtualThreads(true);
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
