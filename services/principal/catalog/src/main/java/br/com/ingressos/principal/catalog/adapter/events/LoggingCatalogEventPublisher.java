package br.com.ingressos.principal.catalog.adapter.events;

import br.com.ingressos.principal.catalog.application.CatalogEventPublisher;
import br.com.ingressos.principal.catalog.domain.CatalogDomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Provisório: só registra o fato no log. O outbox, com publicação no Redpanda, substitui este
 * adaptador sem mudar os casos de uso.
 */
@Component
class LoggingCatalogEventPublisher implements CatalogEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingCatalogEventPublisher.class);

    @Override
    public void publish(CatalogDomainEvent event) {
        log.info("Evento de domínio do catálogo: {}", event);
    }
}
