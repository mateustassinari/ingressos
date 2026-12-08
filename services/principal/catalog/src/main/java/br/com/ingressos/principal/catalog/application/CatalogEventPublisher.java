package br.com.ingressos.principal.catalog.application;

import br.com.ingressos.principal.catalog.domain.CatalogDomainEvent;

/**
 * Porta de saída: anuncia os fatos do catálogo. Chamada dentro da mesma transação da mudança;
 * com o outbox, o evento é gravado junto com o dado e publicado depois.
 */
public interface CatalogEventPublisher {

    void publish(CatalogDomainEvent event);
}
