package br.com.ingressos.inventory;

import br.com.ingressos.inventory.application.PublishedEventDay;
import br.com.ingressos.inventory.domain.EventDayId;
import java.util.List;

/** Sessões publicadas de exemplo para os testes do Inventário. */
final class StockFixtures {

    private StockFixtures() {
    }

    /** Um setor numerado com uma fileira "A" de {@code seats} lugares, a R$ 300, e uma pista. */
    static PublishedEventDay oneRow(EventDayId id, int seats) {
        return new PublishedEventDay(id, List.of(
                new PublishedEventDay.Section("Cadeira", "RESERVED_SEATING", seats,
                        List.of(new PublishedEventDay.Row("A", seats)),
                        List.of(new PublishedEventDay.Tier("Lote único", 30_000, null, null))),
                new PublishedEventDay.Section("Pista", "GENERAL_ADMISSION", 1_000, List.of(),
                        List.of(new PublishedEventDay.Tier("Lote único", 15_000, null, null)))));
    }
}
