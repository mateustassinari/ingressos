package br.com.ingressos.inventory.domain;

/** O prazo da reserva venceu sem pagamento; os assentos voltaram ao estoque. */
public record HoldExpired(HoldId holdId, EventDayId eventDayId) implements InventoryDomainEvent {
}
