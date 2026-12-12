package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.InventoryDomainEvent;

/**
 * Porta de saída: anuncia os fatos do Inventário. Chamada dentro da mesma transação da mudança;
 * com o outbox, o evento é gravado junto com o dado e publicado depois.
 */
public interface InventoryEventPublisher {

    void publish(InventoryDomainEvent event);
}
