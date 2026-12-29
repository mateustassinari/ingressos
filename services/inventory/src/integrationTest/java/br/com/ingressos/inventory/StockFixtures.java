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

    /**
     * Um setor numerado com uma fileira "A" de 20 lugares e três lotes por quantidade: 5 vagas a R$ 150,
     * 5 a R$ 200 e o resto a R$ 260.
     */
    static PublishedEventDay threeTiers(EventDayId id) {
        return new PublishedEventDay(id, List.of(
                new PublishedEventDay.Section("Cadeira", "RESERVED_SEATING", 20,
                        List.of(new PublishedEventDay.Row("A", 20)),
                        List.of(new PublishedEventDay.Tier("Lote 1", 15_000, 5, null),
                                new PublishedEventDay.Tier("Lote 2", 20_000, 5, null),
                                new PublishedEventDay.Tier("Lote 3", 26_000, null, null)))));
    }

    /** Só uma pista: o primeiro lote vende {@code firstTier} vagas a R$ 100, e o resto sai a R$ 150. */
    static PublishedEventDay standing(EventDayId id, int capacity, int firstTier) {
        return new PublishedEventDay(id, List.of(
                new PublishedEventDay.Section("Pista", "GENERAL_ADMISSION", capacity, List.of(),
                        List.of(new PublishedEventDay.Tier("Lote 1", 10_000, firstTier, null),
                                new PublishedEventDay.Tier("Lote 2", 15_000, null, null)))));
    }
}
