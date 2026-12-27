package br.com.ingressos.principal;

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
 * Configuração comum dos testes de integração do principal: aplicação inteira, MockMvc, Postgres e
 * Redpanda em containers. O Inventário, o PSP e o fornecedor do CPF são falsos ({@link StubHoldGateway}, {@link StubPspClient},
 * {@link StubCpfVerification}),
 * e as tarefas agendadas (retomada das sagas, consulta ao PSP) ficam desligadas: os testes as chamam. Com a mesma configuração, o Spring reaproveita o contexto (e os containers) entre classes.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = {
        "checkout.recovery.enabled=false",
        "payment.polling.enabled=false",
        // Todos os testes saem do mesmo endereço.
        "identity.limits.registrations.limit=1000",
        "payment.psp.health.enabled=false",
        "payment.polling.pending-after=PT0S",
        // O mesmo segredo com que os testes assinam o webhook.
        "payment.psp.webhook-secret=local-dev-webhook-secret",
        // Chaves só dos testes. O par que assina o login é criado na hora (TestExternalServicesConfiguration).
        "identity.cpf.encryption-keys.k1=aW50ZWdyYXRpb24tdGVzdC1jcGYtZW5jcnlwdC0wMzI=",
        "identity.cpf.lookup-key=aW50ZWdyYXRpb24tdGVzdC1jcGYtbG9va3VwLS0wMzI="})
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class, RedisTestConfiguration.class,
        TestExternalServicesConfiguration.class})
public @interface PrincipalIntegrationTest {
}
