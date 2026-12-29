package br.com.ingressos.inventory.domain;

/**
 * Fatos que o Inventário anuncia para o resto do sistema. Selado: a lista fica completa aqui.
 * Todos levam a sessão, que é a chave da mensagem: os fatos de uma sessão chegam em ordem.
 */
public sealed interface InventoryDomainEvent
        permits HoldCreated, HoldAwaitingConfirmation, HoldConfirmed, HoldReleased, HoldExpired,
        PriceTierAdvanced, AvailabilityChanged {

    EventDayId eventDayId();
}
