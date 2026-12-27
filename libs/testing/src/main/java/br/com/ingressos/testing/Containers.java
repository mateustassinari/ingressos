package br.com.ingressos.testing;

import org.jspecify.annotations.Nullable;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.MountableFile;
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

    /** Emulador do SQS (ADR 13), mesma imagem do Compose. */
    public static final String ELASTICMQ_IMAGE = "softwaremill/elasticmq-native:1.7.1";

    /** Porta da API do SQS no ElasticMQ. */
    public static final int ELASTICMQ_PORT = 9324;

    /** Contagem do limite de pedidos, mesma imagem do Compose. */
    public static final String REDIS_IMAGE = "redis:8.12.2-alpine";

    private static final int REDIS_PORT = 6379;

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

    public static GenericContainer<?> redis() {
        GenericContainer<?> container = new GenericContainer<>(REDIS_IMAGE);
        container.addExposedPort(REDIS_PORT);
        return container;
    }

    /**
     * Um ElasticMQ com as filas do arquivo de configuração dado, o mesmo que o Compose usa
     * ({@code infra/elasticmq/elasticmq.conf}): o teste roda com as filas e a DLQ de verdade.
     */
    public static GenericContainer<?> elasticmq(String configFile) {
        GenericContainer<?> container = new GenericContainer<>(ELASTICMQ_IMAGE);
        container.addExposedPort(ELASTICMQ_PORT);
        container.withCopyFileToContainer(MountableFile.forHostPath(configFile), "/opt/elasticmq.conf");
        return container;
    }
}
