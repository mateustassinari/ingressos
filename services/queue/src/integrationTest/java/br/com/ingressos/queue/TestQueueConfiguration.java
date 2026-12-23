package br.com.ingressos.queue;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** Relógio, verificação humana e Identidade sob o comando dos testes. */
@TestConfiguration(proxyBeanMethods = false)
class TestQueueConfiguration {

    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock();
    }

    @Bean
    @Primary
    StubHumanVerification stubHumanVerification() {
        return new StubHumanVerification();
    }

    @Bean
    StubIdentity stubIdentity() {
        return new StubIdentity();
    }

    @Bean
    DynamicPropertyRegistrar identityKeysUrl(StubIdentity identity) {
        return registry -> registry.add("queue.identity.keys-url", identity::keysUrl);
    }
}
