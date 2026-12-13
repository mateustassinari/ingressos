package br.com.ingressos.testing;

import org.jspecify.annotations.Nullable;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.redpanda.RedpandaContainer;

/**
 * Containers usados nos testes de integração, com as mesmas imagens de infra/compose.yaml.
 */
public final class Containers {

    /** Mesma imagem do Compose: o teste roda contra a versão que roda localmente. */
    public static final String POSTGRES_IMAGE = "postgres:18.7-alpine";

    /** Mesma imagem do Compose (ADR 12: linha 26.2). */
    public static final String REDPANDA_IMAGE = "redpandadata/redpanda:v26.2.8";

    private Containers() {
    }

    public static PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(POSTGRES_IMAGE);
    }

    private static @Nullable RedpandaContainer sharedRedpanda;

    /**
     * Um Redpanda só por JVM de teste, mesmo com vários contextos do Spring: a máquina tem pouca
     * memória, e cada teste usa tópicos ou chaves próprios.
     */
    public static synchronized RedpandaContainer redpanda() {
        RedpandaContainer container = sharedRedpanda;
        if (container == null) {
            container = new RedpandaContainer(REDPANDA_IMAGE);
            sharedRedpanda = container;
        }
        return container;
    }
}
