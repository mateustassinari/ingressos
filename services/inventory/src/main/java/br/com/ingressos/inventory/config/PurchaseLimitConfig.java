package br.com.ingressos.inventory.config;

import br.com.ingressos.inventory.domain.PurchaseLimit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** O limite de ingressos por conta, o mesmo em todas as sessões. */
@Configuration(proxyBeanMethods = false)
class PurchaseLimitConfig {

    @Bean
    PurchaseLimit purchaseLimit(@Value("${inventory.purchase-limit}") int seats) {
        return new PurchaseLimit(seats);
    }
}
