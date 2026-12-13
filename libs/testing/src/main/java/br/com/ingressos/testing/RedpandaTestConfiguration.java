package br.com.ingressos.testing;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.redpanda.RedpandaContainer;

/**
 * Sobe um Redpanda para o teste e liga a aplicação a ele: {@code @ServiceConnection} troca o
 * endereço do Kafka pelo do container.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedpandaTestConfiguration {

    @Bean
    @ServiceConnection
    RedpandaContainer redpanda() {
        return Containers.redpanda();
    }
}
