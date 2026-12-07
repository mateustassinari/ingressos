package br.com.ingressos.principal.catalog.adapter.web;

import br.com.ingressos.principal.catalog.adapter.web.CatalogResponses.EventDayResponse;
import br.com.ingressos.principal.catalog.adapter.web.EventRequests.PublishEventDay;
import br.com.ingressos.principal.catalog.application.EventDayService;
import br.com.ingressos.principal.catalog.domain.EventDayId;
import br.com.ingressos.principal.catalog.domain.SaleSchedule;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API da sessão: setores, lotes e publicação da venda. */
@RestController
@RequestMapping("/event-days")
class EventDayController {

    private final EventDayService eventDays;

    EventDayController(EventDayService eventDays) {
        this.eventDays = eventDays;
    }

    @GetMapping("/{id}")
    EventDayResponse get(@PathVariable UUID id) {
        return EventDayResponse.from(eventDays.get(new EventDayId(id)));
    }

    @PostMapping("/{id}/sections")
    EventDayResponse addSection(@PathVariable UUID id, @Valid @RequestBody SectionRequest request) {
        eventDays.addSection(new EventDayId(id), request.toDomain());
        return get(id);
    }

    @DeleteMapping("/{id}/sections/{name}")
    EventDayResponse removeSection(@PathVariable UUID id, @PathVariable String name) {
        eventDays.removeSection(new EventDayId(id), name);
        return get(id);
    }

    /** Agenda a venda. Depois disso a sessão fica congelada. */
    @PostMapping("/{id}/publication")
    EventDayResponse publish(@PathVariable UUID id, @Valid @RequestBody PublishEventDay request) {
        eventDays.publish(new EventDayId(id), new SaleSchedule(request.waitingRoomOpensAt(), request.salesOpenAt()));
        return get(id);
    }
}
