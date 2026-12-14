package br.com.ingressos.principal;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Troca os serviços de fora do principal (Inventário e PSP) por falsos: os testes do principal não sobem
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
}
