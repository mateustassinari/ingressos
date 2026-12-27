package br.com.ingressos.queue;

import br.com.ingressos.testing.PostgresTestConfiguration;
import br.com.ingressos.testing.RedisTestConfiguration;
import br.com.ingressos.testing.RedpandaTestConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Aplicação inteira, MockMvc, Postgres e Redpanda em containers. O relógio é o {@link MutableClock}, a
 * verificação humana é a {@link StubHumanVerification} e as chaves do login vêm do {@link StubIdentity}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = {
        "messaging.outbox.publishing.enabled=false",
        // Os testes chamam as pessoas quando querem, com um recuo que cabe numa fila pequena.
        "queue.calling.enabled=false",
        "queue.calling.second-chance-after=3"})
@ActiveProfiles("dev")
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class, RedisTestConfiguration.class,
        TestQueueConfiguration.class})
public @interface QueueIntegrationTest {
}
