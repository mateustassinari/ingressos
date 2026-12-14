package br.com.ingressos.principal;

import br.com.ingressos.testing.PostgresTestConfiguration;
import br.com.ingressos.testing.RedpandaTestConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Configuração comum dos testes de integração do principal: aplicação inteira, MockMvc, Postgres e
 * Redpanda em containers. O Inventário é falso ({@link StubHoldGateway}) e a retomada das sagas fica
 * desligada. Com a mesma configuração, o Spring reaproveita o contexto (e os containers) entre classes.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = "checkout.recovery.enabled=false")
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class, TestInventoryConfiguration.class})
public @interface PrincipalIntegrationTest {
}
