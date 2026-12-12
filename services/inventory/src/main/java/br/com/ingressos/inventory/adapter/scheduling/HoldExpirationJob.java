package br.com.ingressos.inventory.adapter.scheduling;

import br.com.ingressos.inventory.application.HoldExpirationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Roda a expiração de tempos em tempos. Um assento fica preso, no máximo, um intervalo depois de
 * a reserva vencer. Desligável por configuração: os testes chamam a expiração na hora que querem.
 */
@Component
@ConditionalOnProperty(name = "inventory.hold.expiration.enabled", havingValue = "true", matchIfMissing = true)
class HoldExpirationJob {

    private final HoldExpirationService expiration;

    HoldExpirationJob(HoldExpirationService expiration) {
        this.expiration = expiration;
    }

    @Scheduled(fixedDelayString = "${inventory.hold.expiration.interval}")
    void expireDue() {
        expiration.expireDue();
    }
}
