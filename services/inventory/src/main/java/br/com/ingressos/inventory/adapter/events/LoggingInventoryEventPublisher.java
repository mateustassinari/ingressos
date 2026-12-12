package br.com.ingressos.inventory.adapter.events;

import br.com.ingressos.inventory.application.InventoryEventPublisher;
import br.com.ingressos.inventory.domain.InventoryDomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Provisório: só registra o fato no log. O outbox, com publicação no Redpanda, substitui este
 * adaptador sem mudar os casos de uso.
 */
@Component
class LoggingInventoryEventPublisher implements InventoryEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingInventoryEventPublisher.class);

    @Override
    public void publish(InventoryDomainEvent event) {
        log.info("Evento de domínio do Inventário: {}", event);
    }
}
