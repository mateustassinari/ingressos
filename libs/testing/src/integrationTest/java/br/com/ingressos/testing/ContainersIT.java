package br.com.ingressos.testing;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Prova que o Docker e o Testcontainers funcionam na máquina, com a imagem do Compose. */
@Testcontainers
class ContainersIT {

    @Container
    static PostgreSQLContainer postgres = Containers.postgres();

    @Test
    void postgresAnswersWithComposeVersion() throws Exception {
        try (var connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             var result = connection.createStatement().executeQuery("SHOW server_version")) {

            result.next();
            assertThat(result.getString(1)).startsWith("18.7");
        }
    }
}
