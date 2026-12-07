package br.com.ingressos.principal.catalog.adapter.web;

import br.com.ingressos.principal.catalog.adapter.web.CatalogResponses.EventDayResponse;
import br.com.ingressos.principal.catalog.adapter.web.CatalogResponses.EventResponse;
import br.com.ingressos.principal.catalog.adapter.web.EventRequests.CreateEvent;
import br.com.ingressos.principal.catalog.adapter.web.EventRequests.CreateEventDay;
import br.com.ingressos.principal.catalog.adapter.web.EventRequests.RejectEvent;
import br.com.ingressos.principal.catalog.adapter.web.EventRequests.RenameEvent;
import br.com.ingressos.principal.catalog.application.EventDayService;
import br.com.ingressos.principal.catalog.application.EventService;
import br.com.ingressos.principal.catalog.domain.EventDayId;
import br.com.ingressos.principal.catalog.domain.EventId;
import br.com.ingressos.shared.OrganizationId;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API do evento. Mudanças de estado são recursos ({@code /submission}, {@code /approval}) em vez de
 * um PATCH no status: cada uma tem regra própria e o cliente não escolhe o status livremente.
 */
@RestController
@RequestMapping("/events")
class EventController {

    private final EventService events;
    private final EventDayService eventDays;

    EventController(EventService events, EventDayService eventDays) {
        this.events = events;
        this.eventDays = eventDays;
    }

    @PostMapping
    ResponseEntity<EventResponse> create(@Valid @RequestBody CreateEvent request) {
        EventId id = events.create(new OrganizationId(request.organizationId()), request.name());
        return ResponseEntity.created(URI.create("/events/" + id.value()))
                .body(EventResponse.from(events.get(id)));
    }

    @GetMapping("/{id}")
    EventResponse get(@PathVariable UUID id) {
        return EventResponse.from(events.get(new EventId(id)));
    }

    @PutMapping("/{id}/name")
    EventResponse rename(@PathVariable UUID id, @Valid @RequestBody RenameEvent request) {
        events.rename(new EventId(id), request.name());
        return get(id);
    }

    /** O produtor envia o evento para a plataforma analisar. */
    @PostMapping("/{id}/submission")
    EventResponse submit(@PathVariable UUID id) {
        events.submit(new EventId(id));
        return get(id);
    }

    /** A plataforma aprova o evento. */
    @PostMapping("/{id}/approval")
    EventResponse approve(@PathVariable UUID id) {
        events.approve(new EventId(id));
        return get(id);
    }

    /** A plataforma recusa o evento, que volta a rascunho com o motivo. */
    @PostMapping("/{id}/rejection")
    EventResponse reject(@PathVariable UUID id, @Valid @RequestBody RejectEvent request) {
        events.reject(new EventId(id), request.reason());
        return get(id);
    }

    @PostMapping("/{id}/days")
    ResponseEntity<EventDayResponse> createDay(@PathVariable UUID id, @Valid @RequestBody CreateEventDay request) {
        EventDayId dayId = eventDays.create(new EventId(id), request.startsAt());
        return ResponseEntity.created(URI.create("/event-days/" + dayId.value()))
                .body(EventDayResponse.from(eventDays.get(dayId)));
    }

    @GetMapping("/{id}/days")
    List<EventDayResponse> listDays(@PathVariable UUID id) {
        return eventDays.listByEvent(new EventId(id)).stream().map(EventDayResponse::from).toList();
    }
}
