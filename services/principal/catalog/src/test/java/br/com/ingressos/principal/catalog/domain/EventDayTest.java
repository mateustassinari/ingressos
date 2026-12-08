package br.com.ingressos.principal.catalog.domain;

import static br.com.ingressos.principal.catalog.domain.CatalogFixtures.NOW;
import static br.com.ingressos.principal.catalog.domain.CatalogFixtures.SCHEDULE;
import static br.com.ingressos.principal.catalog.domain.CatalogFixtures.STARTS_AT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import br.com.ingressos.shared.OrganizationId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventDayTest {

    private final Event event = CatalogFixtures.approvedEvent();
    private final EventDay day = CatalogFixtures.draftDayOf(event);

    @Test
    void publishesWithSectionsSnapshot() {
        day.addSection(CatalogFixtures.floor());
        day.addSection(CatalogFixtures.upperSeats());

        EventDayPublished published = day.publish(event, SCHEDULE, NOW);

        assertThat(day.status()).isEqualTo(EventDayStatus.PUBLISHED);
        assertThat(published.eventDayId()).isEqualTo(day.id());
        assertThat(published.schedule()).isEqualTo(SCHEDULE);
        assertThat(published.sections()).extracting(Section::name).containsExactly("Pista", "Cadeira Superior");
    }

    @Test
    void cannotPublishWithUnapprovedEvent() {
        Event draft = Event.draft(EventId.random(), OrganizationId.random(), "Rascunho");
        EventDay dayOfDraft = CatalogFixtures.draftDayOf(draft);
        dayOfDraft.addSection(CatalogFixtures.floor());

        assertThatThrownBy(() -> dayOfDraft.publish(draft, SCHEDULE, NOW))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("aprovado");
    }

    @Test
    void cannotPublishWithAnotherEventDaysEvent() {
        day.addSection(CatalogFixtures.floor());

        assertThatThrownBy(() -> day.publish(CatalogFixtures.approvedEvent(), SCHEDULE, NOW))
                .isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void cannotPublishWithoutSections() {
        assertThatThrownBy(() -> day.publish(event, SCHEDULE, NOW))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("setor");
    }

    @Test
    void waitingRoomMustOpenInTheFuture() {
        day.addSection(CatalogFixtures.floor());
        Instant later = SCHEDULE.waitingRoomOpensAt().plusSeconds(1);

        assertThatThrownBy(() -> day.publish(event, SCHEDULE, later))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("futuro");
    }

    @Test
    void salesMustOpenBeforeEventDayStarts() {
        day.addSection(CatalogFixtures.floor());
        var tooLate = new SaleSchedule(STARTS_AT.minusSeconds(60), STARTS_AT);

        assertThatThrownBy(() -> day.publish(event, tooLate, NOW))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("antes do início");
    }

    @Test
    void tierDateBeforeSalesOpenFails() {
        var tiers = List.of(
                new PriceTier("Lote 1", Money.of("150"), null, SCHEDULE.salesOpenAt().minusSeconds(1)),
                PriceTier.last("Lote 2", Money.of("200")));
        day.addSection(Section.generalAdmission("Pista", 100, tiers));

        assertThatThrownBy(() -> day.publish(event, SCHEDULE, NOW))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("data de virada");
    }

    @Test
    void tierDateWithinSalesWindowPasses() {
        var tiers = List.of(
                new PriceTier("Lote 1", Money.of("150"), null, CatalogFixtures.afterSalesOpen(Duration.ofDays(7))),
                PriceTier.last("Lote 2", Money.of("200")));
        day.addSection(Section.generalAdmission("Pista", 100, tiers));

        assertThat(day.publish(event, SCHEDULE, NOW).sections()).hasSize(1);
    }

    @Test
    void duplicateSectionNameFails() {
        day.addSection(CatalogFixtures.floor());

        assertThatThrownBy(() -> day.addSection(Section.generalAdmission("pista", 10, CatalogFixtures.twoTiers())))
                .isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void removesSectionBeforePublishing() {
        day.addSection(CatalogFixtures.floor());
        day.removeSection("Pista");

        assertThat(day.sections()).isEmpty();
    }

    @Test
    void configurationFreezesAfterPublishing() {
        day.addSection(CatalogFixtures.floor());
        day.publish(event, SCHEDULE, NOW);

        assertThatThrownBy(() -> day.addSection(CatalogFixtures.upperSeats()))
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("já foi publicada");
        assertThatThrownBy(() -> day.removeSection("Pista")).isInstanceOf(DomainRuleViolation.class);
        assertThatThrownBy(() -> day.publish(event, SCHEDULE, NOW)).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void sectionListCannotBeModifiedFromOutside() {
        day.addSection(CatalogFixtures.floor());

        assertThatThrownBy(() -> day.sections().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
