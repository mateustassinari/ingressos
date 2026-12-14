package br.com.ingressos.principal.checkout.adapter.scheduling;

import br.com.ingressos.principal.checkout.application.CheckoutService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Retoma as sagas paradas num passo: o Inventário estava fora, o PSP demorou, ou o principal caiu no
 * meio. Desligável por configuração: os testes chamam a retomada quando querem.
 */
@Component
@ConditionalOnProperty(name = "checkout.recovery.enabled", havingValue = "true", matchIfMissing = true)
class SagaRecoveryJob {

    private final CheckoutService checkout;

    SagaRecoveryJob(CheckoutService checkout) {
        this.checkout = checkout;
    }

    @Scheduled(fixedDelayString = "${checkout.recovery.interval}")
    void resume() {
        checkout.resumeDue();
    }
}
