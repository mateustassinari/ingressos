package br.com.ingressos.principal.catalog.adapter.web;

import br.com.ingressos.principal.catalog.domain.Event;
import br.com.ingressos.principal.catalog.domain.EventDay;
import br.com.ingressos.principal.catalog.domain.EventDayStatus;
import br.com.ingressos.principal.catalog.domain.EventStatus;
import br.com.ingressos.principal.catalog.domain.PriceTier;
import br.com.ingressos.principal.catalog.domain.SaleSchedule;
import br.com.ingressos.principal.catalog.domain.SeatMap;
import br.com.ingressos.principal.catalog.domain.Section;
import br.com.ingressos.principal.catalog.domain.SectionMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Corpos das respostas. Separados do domínio: a API pública não muda quando o modelo interno muda. */
final class CatalogResponses {

    private CatalogResponses() {
    }

    record EventResponse(UUID id, UUID organizationId, String name, EventStatus status,
            @Nullable String rejectionReason) {

        static EventResponse from(Event event) {
            return new EventResponse(event.id().value(), event.organizationId().value(), event.name(),
                    event.status(), event.rejectionReason());
        }
    }

    record EventDayResponse(UUID id, UUID eventId, Instant startsAt, EventDayStatus status,
            @Nullable Instant waitingRoomOpensAt, @Nullable Instant salesOpenAt, List<SectionResponse> sections) {

        static EventDayResponse from(EventDay day) {
            SaleSchedule schedule = day.schedule();
            return new EventDayResponse(day.id().value(), day.eventId().value(), day.startsAt(), day.status(),
                    schedule == null ? null : schedule.waitingRoomOpensAt(),
                    schedule == null ? null : schedule.salesOpenAt(),
                    day.sections().stream().map(SectionResponse::from).toList());
        }
    }

    record SectionResponse(String name, SectionMode mode, int capacity, List<SeatRowResponse> seatRows,
            List<PriceTierResponse> priceTiers) {

        static SectionResponse from(Section section) {
            SeatMap map = section.seatMap();
            List<SeatRowResponse> rows = map == null
                    ? List.of()
                    : map.rows().stream().map(r -> new SeatRowResponse(r.label(), r.seats())).toList();
            return new SectionResponse(section.name(), section.mode(), section.capacity(), rows,
                    section.priceTiers().stream().map(PriceTierResponse::from).toList());
        }
    }

    record SeatRowResponse(String label, int seats) {
    }

    record PriceTierResponse(String name, String price, @Nullable Integer maxQuantity,
            @Nullable Instant availableUntil) {

        static PriceTierResponse from(PriceTier tier) {
            return new PriceTierResponse(tier.name(), tier.price().toPlainString(), tier.maxQuantity(),
                    tier.availableUntil());
        }
    }
}
