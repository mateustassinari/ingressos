package br.com.ingressos.principal;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Troca o cliente HTTP do Inventário pelo {@link StubHoldGateway}: os testes do principal não sobem o Inventário. */
@TestConfiguration(proxyBeanMethods = false)
class TestInventoryConfiguration {

    @Bean
    @Primary
    StubHoldGateway stubHoldGateway() {
        return new StubHoldGateway();
    }
}
