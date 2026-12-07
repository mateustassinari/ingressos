package br.com.ingressos.principal.catalog.application;

import br.com.ingressos.principal.catalog.domain.Event;
import br.com.ingressos.principal.catalog.domain.EventDay;
import br.com.ingressos.principal.catalog.domain.EventDayId;
import br.com.ingressos.principal.catalog.domain.EventId;
import br.com.ingressos.principal.catalog.domain.SaleSchedule;
import br.com.ingressos.principal.catalog.domain.Section;
import br.com.ingressos.shared.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Casos de uso da sessão: montar setores e lotes, e publicar a venda. */
@Service
@Transactional
public class EventDayService {

    private final EventRepository events;
    private final EventDayRepository eventDays;
    private final CatalogEventPublisher publisher;
    private final Clock clock;

    public EventDayService(EventRepository events, EventDayRepository eventDays, CatalogEventPublisher publisher,
            Clock clock) {
        this.events = events;
        this.eventDays = eventDays;
        this.publisher = publisher;
        this.clock = clock;
    }

    public EventDayId create(EventId eventId, Instant startsAt) {
        Event event = loadEvent(eventId);
        EventDay eventDay = EventDay.draft(EventDayId.random(), event.id(), startsAt);
        eventDays.save(eventDay);
        return eventDay.id();
    }

    @Transactional(readOnly = true)
    public EventDay get(EventDayId id) {
        return load(id);
    }

    @Transactional(readOnly = true)
    public List<EventDay> listByEvent(EventId eventId) {
        loadEvent(eventId);
        return eventDays.findByEventId(eventId);
    }

    public void addSection(EventDayId id, Section section) {
        EventDay eventDay = load(id);
        eventDay.addSection(section);
        eventDays.save(eventDay);
    }

    public void removeSection(EventDayId id, String sectionName) {
        EventDay eventDay = load(id);
        eventDay.removeSection(sectionName);
        eventDays.save(eventDay);
    }

    /** Publica a venda. O evento é carregado para o domínio conferir se está aprovado. */
    public void publish(EventDayId id, SaleSchedule schedule) {
        EventDay eventDay = load(id);
        Event event = loadEvent(eventDay.eventId());
        var published = eventDay.publish(event, schedule, clock.instant());
        eventDays.save(eventDay);
        publisher.publish(published);
    }

    private EventDay load(EventDayId id) {
        return eventDays.findById(id)
                .orElseThrow(() -> new NotFoundException("Sessão não encontrada: " + id.value()));
    }

    private Event loadEvent(EventId id) {
        return events.findById(id).orElseThrow(() -> new NotFoundException("Evento não encontrado: " + id.value()));
    }
}
