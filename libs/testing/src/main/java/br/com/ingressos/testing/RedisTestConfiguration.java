package br.com.ingressos.testing;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;

/**
 * Sobe um Redis para o teste e liga a aplicação a ele. A espera é maior que a de produção: numa máquina ocupada, a
 * primeira conexão demora, e o limite de pedidos deixaria passar.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisTestConfiguration {

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return Containers.redis();
    }

    @Bean
    DynamicPropertyRegistrar patientRedis() {
        return registry -> {
            registry.add("spring.data.redis.timeout", () -> "10s");
            registry.add("spring.data.redis.connect-timeout", () -> "10s");
        };
    }
}
