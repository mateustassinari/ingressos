package br.com.ingressos.principal.catalog.application;

import br.com.ingressos.principal.catalog.domain.Event;
import br.com.ingressos.principal.catalog.domain.EventId;
import br.com.ingressos.shared.NotFoundException;
import br.com.ingressos.shared.OrganizationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso do evento. Cada método é uma transação: carrega o agregado, pede a ele a mudança
 * (as regras ficam no domínio), salva e anuncia o fato.
 */
@Service
@Transactional
public class EventService {

    private final EventRepository events;
    private final CatalogEventPublisher publisher;

    public EventService(EventRepository events, CatalogEventPublisher publisher) {
        this.events = events;
        this.publisher = publisher;
    }

    public EventId create(OrganizationId organizationId, String name) {
        Event event = Event.draft(EventId.random(), organizationId, name);
        events.save(event);
        return event.id();
    }

    @Transactional(readOnly = true)
    public Event get(EventId id) {
        return load(id);
    }

    public void rename(EventId id, String name) {
        Event event = load(id);
        event.rename(name);
        events.save(event);
    }

    public void submit(EventId id) {
        Event event = load(id);
        var submitted = event.submit();
        events.save(event);
        publisher.publish(submitted);
    }

    public void approve(EventId id) {
        Event event = load(id);
        var approved = event.approve();
        events.save(event);
        publisher.publish(approved);
    }

    public void reject(EventId id, String reason) {
        Event event = load(id);
        event.reject(reason);
        events.save(event);
    }

    private Event load(EventId id) {
        return events.findById(id).orElseThrow(() -> new NotFoundException("Evento não encontrado: " + id.value()));
    }
}
