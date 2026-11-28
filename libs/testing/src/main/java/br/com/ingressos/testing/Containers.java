package br.com.ingressos.testing;

import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Containers usados nos testes de integração, com as mesmas imagens de infra/compose.yaml.
 */
public final class Containers {

    /** Mesma imagem do Compose: o teste roda contra a versão que roda localmente. */
    public static final String POSTGRES_IMAGE = "postgres:18.7-alpine";

    private Containers() {
    }

    public static PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(POSTGRES_IMAGE);
    }
}
