package br.com.ingressos.principal.messaging;

import br.com.ingressos.outbox.OutboxPublisher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Publica o outbox em intervalos curtos. Um evento leva, no máximo, um intervalo para sair.
 * Desligável por configuração: os testes que só olham a tabela não precisam do envio.
 */
@Component
@ConditionalOnProperty(name = "messaging.outbox.publishing.enabled", havingValue = "true", matchIfMissing = true)
class OutboxPublishingJob {

    private final OutboxPublisher publisher;

    OutboxPublishingJob(OutboxPublisher publisher) {
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${messaging.outbox.publishing.interval}")
    void publish() {
        publisher.publishPending();
    }
}
