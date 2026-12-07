package br.com.ingressos.testing;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Sobe um Postgres para o teste e liga a aplicação a ele. {@code @ServiceConnection} troca a URL,
 * o usuário e a senha do datasource pelos do container, sem propriedade escrita à mão.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return Containers.postgres();
    }
}
