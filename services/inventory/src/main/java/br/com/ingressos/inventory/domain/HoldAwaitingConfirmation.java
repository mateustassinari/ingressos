package br.com.ingressos.inventory.domain;

import java.time.Instant;

/** O Checkout iniciou o pagamento: a reserva não vence mais no prazo normal, só em {@code deadline}. */
public record HoldAwaitingConfirmation(HoldId holdId, EventDayId eventDayId, Instant deadline)
        implements InventoryDomainEvent {
}
