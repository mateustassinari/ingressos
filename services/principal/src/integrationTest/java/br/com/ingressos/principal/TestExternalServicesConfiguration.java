package br.com.ingressos.principal;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Troca os serviços de fora do principal (Inventário, PSP e verificação do CPF) por falsos: os testes do principal não sobem
 * outros processos. Os clientes HTTP de verdade têm testes próprios, nos módulos.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestExternalServicesConfiguration {

    @Bean
    @Primary
    StubHoldGateway stubHoldGateway() {
        return new StubHoldGateway();
    }

    @Bean
    @Primary
    StubPspClient stubPspClient() {
        return new StubPspClient();
    }

    @Bean
    @Primary
    StubCpfVerification stubCpfVerification() {
        return new StubCpfVerification();
    }

    /** Um par de chaves novo a cada execução, no formato em que a variável de ambiente o traria. */
    @Bean
    DynamicPropertyRegistrar loginSigningKey() throws JOSEException {
        String key = new ECKeyGenerator(Curve.P_256).keyID("integration-test").generate().toJSONString();
        return registry -> registry.add("identity.token.signing-key", () -> key);
    }
}
