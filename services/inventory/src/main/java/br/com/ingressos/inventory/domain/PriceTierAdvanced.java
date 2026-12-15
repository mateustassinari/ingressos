package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.Money;

/** A reserva que pegou a última vaga de um lote fez o próximo valer. */
public record PriceTierAdvanced(EventDayId eventDayId, String section, String fromTier, String toTier,
        Money newPrice) implements InventoryDomainEvent {
}
