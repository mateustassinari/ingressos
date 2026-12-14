package br.com.ingressos.principal.payment.adapter.scheduling;

import br.com.ingressos.principal.payment.application.PaymentResultService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Consulta de segurança: busca no PSP o resultado das cobranças cujo webhook não chegou. */
@Component
@ConditionalOnProperty(name = "payment.polling.enabled", havingValue = "true", matchIfMissing = true)
class PendingPaymentJob {

    private final PaymentResultService results;

    PendingPaymentJob(PaymentResultService results) {
        this.results = results;
    }

    @Scheduled(fixedDelayString = "${payment.polling.interval}")
    void poll() {
        results.pollPending();
    }
}
