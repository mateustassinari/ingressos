package br.com.ingressos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.domain.PriceLadder.Advance;
import br.com.ingressos.inventory.domain.PriceLadder.Position;
import br.com.ingressos.inventory.domain.PriceLadder.Tier;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceLadderTest {

    private static final Money P150 = Money.of("150");
    private static final Money P200 = Money.of("200");
    private static final Money P260 = Money.of("260");

    /** Lote 1 com 3 vagas, lote 2 com 2, lote 3 até esgotar. */
    private final List<Tier> tiers = List.of(
            new Tier("Lote 1", P150, 3), new Tier("Lote 2", P200, 2), new Tier("Lote 3", P260, null));

    @Test
    void seatsInsideTheTierKeepItsPrice() {
        var result = PriceLadder.assign(tiers, new Position(0, 0), 2);

        assertThat(result.prices()).containsExactly(P150, P150);
        assertThat(result.next()).isEqualTo(new Position(0, 2));
        assertThat(result.advances()).isEmpty();
    }

    /** Quem pega a última vaga do lote faz o próximo valer, já para o próximo comprador. */
    @Test
    void takingTheLastSeatOfATierAdvancesIt() {
        var result = PriceLadder.assign(tiers, new Position(0, 2), 1);

        assertThat(result.prices()).containsExactly(P150);
        assertThat(result.next()).isEqualTo(new Position(1, 0));
        assertThat(result.advances()).containsExactly(new Advance("Lote 1", "Lote 2", P200));
    }

    /** Uma reserva que atravessa a virada paga cada assento pelo lote dele. */
    @Test
    void aHoldAcrossTheBoundaryPaysEachSeatByItsTier() {
        var result = PriceLadder.assign(tiers, new Position(0, 1), 3);

        assertThat(result.prices()).containsExactly(P150, P150, P200);
        assertThat(result.next()).isEqualTo(new Position(1, 1));
    }

    @Test
    void aHoldCanCrossMoreThanOneTier() {
        var result = PriceLadder.assign(tiers, new Position(0, 2), 4);

        assertThat(result.prices()).containsExactly(P150, P200, P200, P260);
        assertThat(result.advances()).extracting(Advance::toTier).containsExactly("Lote 2", "Lote 3");
        assertThat(result.next()).isEqualTo(new Position(2, 1));
    }

    @Test
    void theLastTierNeverAdvances() {
        var result = PriceLadder.assign(tiers, new Position(2, 500), 6);

        assertThat(result.prices()).containsOnly(P260);
        assertThat(result.next()).isEqualTo(new Position(2, 506));
        assertThat(result.advances()).isEmpty();
    }

    /** Lote que vira só por data não acaba por vender muito. */
    @Test
    void aTierWithoutQuantityDoesNotAdvanceByCount() {
        var byDate = List.of(new Tier("Pré-venda", P150, null), new Tier("Geral", P200, null));

        var result = PriceLadder.assign(byDate, new Position(0, 10_000), 3);

        assertThat(result.prices()).containsOnly(P150);
        assertThat(result.advances()).isEmpty();
    }

    /** Na hora marcada o lote já não vale; um instante antes, ainda vale. */
    @Test
    void aTierEndsExactlyAtItsDate() {
        Instant midnight = Instant.parse("2027-02-11T03:00:00Z");

        assertThat(Tier.at(midnight.minusNanos(1_000), "Lote 1", P150, null, midnight).ended()).isFalse();
        assertThat(Tier.at(midnight, "Lote 1", P150, null, midnight).ended()).isTrue();
        assertThat(Tier.at(midnight, "Lote 1", P150, null, null).ended()).isFalse();
    }

    @Test
    void aTierEndedByDateGivesWayToTheNext() {
        var byDate = List.of(new Tier("Lote 1", P150, 100, true), new Tier("Lote 2", P200, null));

        var result = PriceLadder.assign(byDate, new Position(0, 40), 2);

        assertThat(result.prices()).containsExactly(P200, P200);
        assertThat(result.next()).isEqualTo(new Position(1, 2));
        assertThat(result.advances()).containsExactly(new Advance("Lote 1", "Lote 2", P200));
    }

    /** Ninguém reservou enquanto dois lotes acabavam: o próximo comprador já cai no terceiro. */
    @Test
    void severalEndedTiersAreSkippedAtOnce() {
        var byDate = List.of(new Tier("Lote 1", P150, null, true), new Tier("Lote 2", P200, null, true),
                new Tier("Lote 3", P260, null));

        assertThat(PriceLadder.current(byDate, new Position(0, 7))).isEqualTo(new Position(2, 0));
        var result = PriceLadder.assign(byDate, new Position(0, 7), 1);
        assertThat(result.prices()).containsExactly(P260);
        assertThat(result.advances()).extracting(Advance::toTier).containsExactly("Lote 2", "Lote 3");
    }

    /** O lote 1 acaba por quantidade no meio da reserva, e a data do lote 2 já tinha passado. */
    @Test
    void aTierEndedBeforeItsTurnIsNeverSold() {
        var byDate = List.of(new Tier("Lote 1", P150, 3), new Tier("Lote 2", P200, 50, true), new Tier("Lote 3", P260, null));

        var result = PriceLadder.assign(byDate, new Position(0, 2), 2);

        assertThat(result.prices()).containsExactly(P150, P260);
        assertThat(result.next()).isEqualTo(new Position(2, 1));
    }

    /** O preço só sobe: a contagem nunca anda para trás, para qualquer sequência de reservas. */
    @Test
    void priceNeverGoesDownOverAnySequenceOfHolds() {
        for (int sizes = 0; sizes < 6 * 6 * 6; sizes++) {
            int[] holds = {1 + sizes % 6, 1 + sizes / 6 % 6, 1 + sizes / 36};
            Position at = new Position(0, 0);
            Money last = Money.ZERO;
            for (int seats : holds) {
                var result = PriceLadder.assign(tiers, at, seats);
                for (Money price : result.prices()) {
                    assertThat(price.cents()).as("reservas %s", List.of(holds[0], holds[1], holds[2]))
                            .isGreaterThanOrEqualTo(last.cents());
                    last = price;
                }
                at = result.next();
            }
        }
    }
}
