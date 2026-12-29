package br.com.ingressos.inventory;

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

/**
 * Aplicação inteira, MockMvc, Postgres e Redpanda em containers; o contexto é reaproveitado entre as classes.
 * O relógio é o {@link MutableClock}, e a expiração e o aviso de vagas agendados ficam desligados: os
 * testes os chamam quando querem.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = {"inventory.hold.expiration.enabled=false", "inventory.availability.enabled=false"})
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class, RedisTestConfiguration.class,
        TestClockConfiguration.class})
public @interface InventoryIntegrationTest {
}
