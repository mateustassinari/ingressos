package br.com.ingressos.principal.catalog.domain;

import java.time.Instant;
import java.util.List;

/**
 * A venda da sessão foi agendada. Leva o snapshot completo (setores, mapas e lotes):
 * o Inventário e a Fila montam o estoque e a sala a partir dele, sem consultar o catálogo.
 */
public record EventDayPublished(EventDayId eventDayId, EventId eventId, Instant startsAt, SaleSchedule schedule,
        List<Section> sections) implements CatalogDomainEvent {

    public EventDayPublished {
        sections = List.copyOf(sections);
    }
}
