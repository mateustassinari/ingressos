package br.com.ingressos.principal.catalog.adapter.events;

import br.com.ingressos.principal.catalog.domain.EventApproved;
import br.com.ingressos.principal.catalog.domain.EventDayPublished;
import br.com.ingressos.principal.catalog.domain.EventSubmitted;
import br.com.ingressos.principal.catalog.domain.PriceTier;
import br.com.ingressos.principal.catalog.domain.SeatMap;
import br.com.ingressos.principal.catalog.domain.SeatRow;
import br.com.ingressos.principal.catalog.domain.Section;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * O JSON de cada evento do catálogo, versão 1. São contratos com outros serviços, separados do
 * domínio de propósito: o domínio pode mudar sem quebrar quem consome. Exemplo de cada um em
 * {@code libs/testing/src/main/resources/contracts/}.
 */
final class CatalogMessages {

    private CatalogMessages() {
    }

    record EventSubmittedV1(UUID eventId, UUID organizationId) {

        static EventSubmittedV1 of(EventSubmitted event) {
            return new EventSubmittedV1(event.eventId().value(), event.organizationId().value());
        }
    }

    record EventApprovedV1(UUID eventId, UUID organizationId) {

        static EventApprovedV1 of(EventApproved event) {
            return new EventApprovedV1(event.eventId().value(), event.organizationId().value());
        }
    }

    /** Snapshot completo da sessão: o Inventário e a Fila montam estoque e sala só com isto. */
    record EventDayPublishedV1(UUID eventDayId, UUID eventId, Instant startsAt, Instant waitingRoomOpensAt,
            Instant salesOpenAt, List<SectionV1> sections) {

        static EventDayPublishedV1 of(EventDayPublished event) {
            return new EventDayPublishedV1(event.eventDayId().value(), event.eventId().value(), event.startsAt(),
                    event.schedule().waitingRoomOpensAt(), event.schedule().salesOpenAt(),
                    event.sections().stream().map(SectionV1::of).toList());
        }
    }

    /** Preço em centavos, sem ponto flutuante. Na pista, {@code rows} vem vazia. */
    record SectionV1(String name, String mode, int capacity, List<RowV1> rows, List<PriceTierV1> priceTiers) {

        static SectionV1 of(Section section) {
            SeatMap map = section.seatMap();
            List<RowV1> rows = map == null ? List.of() : map.rows().stream().map(RowV1::of).toList();
            return new SectionV1(section.name(), section.mode().name(), section.capacity(), rows,
                    section.priceTiers().stream().map(PriceTierV1::of).toList());
        }
    }

    record RowV1(String label, int seats) {

        static RowV1 of(SeatRow row) {
            return new RowV1(row.label(), row.seats());
        }
    }

    record PriceTierV1(String name, long priceCents, @Nullable Integer maxQuantity, @Nullable Instant availableUntil) {

        static PriceTierV1 of(PriceTier tier) {
            return new PriceTierV1(tier.name(), tier.price().cents(), tier.maxQuantity(), tier.availableUntil());
        }
    }
}
