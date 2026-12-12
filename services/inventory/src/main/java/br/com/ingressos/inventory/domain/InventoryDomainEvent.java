package br.com.ingressos.inventory.domain;

/** Fatos que o Inventário anuncia para o resto do sistema. Selado: a lista fica completa aqui. */
public sealed interface InventoryDomainEvent permits HoldCreated, HoldReleased, HoldExpired {
}
