package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.EventDayId;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * O snapshot da sessão publicada pelo catálogo, do jeito que o Inventário precisa dele.
 * Hoje chega pelos testes; com a mensageria, chega pelo evento {@code EventDayPublished}.
 */
public record PublishedEventDay(EventDayId eventDayId, List<Section> sections) {

    public PublishedEventDay {
        sections = List.copyOf(sections);
    }

    /**
     * Setor da sessão.
     *
     * @param rows vazia na pista; no numerado, as fileiras do mapa
     */
    public record Section(String name, String mode, int capacity, List<Row> rows, List<Tier> tiers) {

        public Section {
            rows = List.copyOf(rows);
            tiers = List.copyOf(tiers);
        }
    }

    public record Row(String label, int seats) {
    }

    public record Tier(String name, long priceCents, @Nullable Integer maxQuantity,
            @Nullable Instant availableUntil) {
    }
}
