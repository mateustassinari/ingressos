package br.com.ingressos.principal.catalog.domain;

/** Fatos que o catálogo anuncia para o resto do sistema. Selado: a lista fica completa aqui. */
public sealed interface CatalogDomainEvent permits EventSubmitted, EventApproved, EventDayPublished {
}
