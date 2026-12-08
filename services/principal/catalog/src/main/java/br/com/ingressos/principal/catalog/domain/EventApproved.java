package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.OrganizationId;

/** A plataforma aprovou o evento; as sessões dele podem ser publicadas. */
public record EventApproved(EventId eventId, OrganizationId organizationId) implements CatalogDomainEvent {
}
