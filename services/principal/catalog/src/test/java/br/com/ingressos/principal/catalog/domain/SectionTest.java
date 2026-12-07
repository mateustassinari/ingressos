package br.com.ingressos.principal.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SectionTest {

    private static final Instant FEB_10 = Instant.parse("2027-02-10T00:00:00Z");
    private static final Instant FEB_20 = Instant.parse("2027-02-20T00:00:00Z");

    @Test
    void reservedSeatingTakesCapacityFromMap() {
        Section section = CatalogFixtures.upperSeats();

        assertThat(section.mode()).isEqualTo(SectionMode.RESERVED_SEATING);
        assertThat(section.capacity()).isEqualTo(40);
    }

    @Test
    void generalAdmissionHasNoMap() {
        Section section = CatalogFixtures.floor();

        assertThat(section.seatMap()).isNull();
        assertThat(section.capacity()).isEqualTo(5_000);
    }

    @Test
    void reservedSeatingWithoutMapFails() {
        assertThatThrownBy(() -> new Section("Cadeira", SectionMode.RESERVED_SEATING, 10, null,
                CatalogFixtures.twoTiers()))
                .isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void mapWithDuplicateRowFails() {
        assertThatThrownBy(() -> new SeatMap(List.of(new SeatRow("A", 10), new SeatRow("A", 5))))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("Fileira repetida");
    }

    @Test
    void priceMustStrictlyIncrease() {
        var tiers = List.of(
                new PriceTier("Lote 1", Money.of("150"), 1_000, null),
                PriceTier.last("Lote 2", Money.of("150")));

        assertThatThrownBy(() -> Section.generalAdmission("Pista", 100, tiers))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("precisa subir");
    }

    @Test
    void nonLastTierNeedsTrigger() {
        var tiers = List.of(
                PriceTier.last("Lote 1", Money.of("150")),
                PriceTier.last("Lote 2", Money.of("200")));

        assertThatThrownBy(() -> Section.generalAdmission("Pista", 100, tiers))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("gatilho");
    }

    @Test
    void lastTierHasNoTrigger() {
        var tiers = List.of(new PriceTier("Lote único", Money.of("150"), 100, null));

        assertThatThrownBy(() -> Section.generalAdmission("Pista", 100, tiers))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("último lote");
    }

    @Test
    void tierDatesMustAdvance() {
        var tiers = List.of(
                new PriceTier("Lote 1", Money.of("150"), null, FEB_20),
                new PriceTier("Lote 2", Money.of("200"), null, FEB_10),
                PriceTier.last("Lote 3", Money.of("250")));

        assertThatThrownBy(() -> Section.generalAdmission("Pista", 100, tiers))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("datas de virada");
    }

    @Test
    void acceptsQuantityAndDateTriggersOnTheSameTier() {
        var tiers = List.of(
                new PriceTier("Lote 1", Money.of("150"), 1_000, FEB_10),
                new PriceTier("Lote 2", Money.of("200"), null, FEB_20),
                PriceTier.last("Lote 3", Money.of("250")));

        assertThat(Section.generalAdmission("Pista", 5_000, tiers).priceTiers()).hasSize(3);
    }

    @Test
    void sectionWithoutTiersFails() {
        assertThatThrownBy(() -> Section.generalAdmission("Pista", 100, List.of()))
                .isInstanceOf(DomainRuleViolation.class);
    }
}
