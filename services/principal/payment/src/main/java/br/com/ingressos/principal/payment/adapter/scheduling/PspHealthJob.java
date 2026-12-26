package br.com.ingressos.principal.payment.adapter.scheduling;

import br.com.ingressos.principal.payment.application.PspHealthMonitor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Avisa a queda do PSP e testa a volta dele. */
@Component
@ConditionalOnProperty(name = "payment.psp.health.enabled", havingValue = "true", matchIfMissing = true)
class PspHealthJob {

    private final PspHealthMonitor monitor;

    PspHealthJob(PspHealthMonitor monitor) {
        this.monitor = monitor;
    }

    @Scheduled(fixedDelayString = "${payment.psp.health.check-interval}")
    void check() {
        monitor.check();
    }
}
