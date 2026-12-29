package br.com.ingressos.inventory.adapter.scheduling;

import br.com.ingressos.inventory.application.AvailabilityService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Avisa a Fila de quantas vagas restam. Desligável: os testes avisam quando querem, e a instalação ingênua não avisa. */
@Component
@ConditionalOnProperty(name = "inventory.availability.enabled", havingValue = "true", matchIfMissing = true)
class AvailabilityJob {

    private final AvailabilityService availability;

    AvailabilityJob(AvailabilityService availability) {
        this.availability = availability;
    }

    @Scheduled(fixedDelayString = "${inventory.availability.interval}")
    void announce() {
        availability.announceChanges();
    }
}
