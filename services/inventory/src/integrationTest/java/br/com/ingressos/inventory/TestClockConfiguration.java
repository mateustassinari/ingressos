package br.com.ingressos.inventory;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** Troca o relógio real pelo {@link MutableClock} e a Fila pela {@link StubQueue} em toda a aplicação. */
@TestConfiguration(proxyBeanMethods = false)
class TestClockConfiguration {

    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock();
    }

    @Bean
    StubQueue stubQueue() {
        return new StubQueue();
    }

    /** Com {@code test.queue.reachable=false}, o Inventário nunca alcança a Fila. */
    @Bean
    DynamicPropertyRegistrar queueKeysUrl(StubQueue queue, Environment environment) {
        boolean reachable = environment.getProperty("test.queue.reachable", Boolean.class, true);
        return registry -> registry.add("inventory.queue.keys-url",
                () -> reachable ? queue.keysUrl() : "http://127.0.0.1:1/keys");
    }
}
