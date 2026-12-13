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
 * Redpanda em containers. Com a mesma configuração, o Spring reaproveita o contexto (e os containers)
 * entre classes.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class})
public @interface PrincipalIntegrationTest {
}
