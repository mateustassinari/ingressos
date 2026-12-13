package br.com.ingressos.inventory.adapter.messaging;

import br.com.ingressos.inventory.application.PublishedEventDay;
import br.com.ingressos.inventory.domain.EventDayId;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * O evento {@code EventDayPublished}, versão 1, do jeito que o Inventário lê. Só os campos que
 * ele usa; os outros (horários da venda, id do evento) são ignorados. Exemplo do JSON em
 * {@code libs/testing/src/main/resources/contracts/event-day-published.v1.json}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record EventDayPublishedV1(UUID eventDayId, List<Section> sections) {

    PublishedEventDay toStock() {
        return new PublishedEventDay(new EventDayId(eventDayId), sections.stream().map(Section::toStock).toList());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Section(String name, String mode, int capacity, List<Row> rows, List<PriceTier> priceTiers) {

        PublishedEventDay.Section toStock() {
            return new PublishedEventDay.Section(name, mode, capacity,
                    rows.stream().map(r -> new PublishedEventDay.Row(r.label(), r.seats())).toList(),
                    priceTiers.stream().map(t -> new PublishedEventDay.Tier(t.name(), t.priceCents(),
                            t.maxQuantity(), t.availableUntil())).toList());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Row(String label, int seats) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PriceTier(String name, long priceCents, @Nullable Integer maxQuantity, @Nullable Instant availableUntil) {
    }
}
