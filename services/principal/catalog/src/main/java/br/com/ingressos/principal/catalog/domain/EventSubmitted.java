package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.OrganizationId;

/** O produtor enviou o evento para aprovação. */
public record EventSubmitted(EventId eventId, OrganizationId organizationId) implements CatalogDomainEvent {
}
