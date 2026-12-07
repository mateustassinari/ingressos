package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.Money;
import br.com.ingressos.shared.OrganizationId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Dados de exemplo para os testes do catálogo. */
final class CatalogFixtures {

    static final Instant NOW = Instant.parse("2027-01-10T12:00:00Z");
    static final Instant STARTS_AT = Instant.parse("2027-03-20T21:00:00Z");
    static final SaleSchedule SCHEDULE = new SaleSchedule(
            Instant.parse("2027-02-01T11:00:00Z"), Instant.parse("2027-02-01T12:00:00Z"));

    private CatalogFixtures() {
    }

    static Event approvedEvent() {
        Event event = Event.draft(EventId.random(), OrganizationId.random(), "Show da Banda");
        event.submit();
        event.approve();
        return event;
    }

    static List<PriceTier> twoTiers() {
        return List.of(
                new PriceTier("Lote 1", Money.of("150"), 1_000, null),
                PriceTier.last("Lote 2", Money.of("200")));
    }

    static Section floor() {
        return Section.generalAdmission("Pista", 5_000, twoTiers());
    }

    static Section upperSeats() {
        var map = new SeatMap(List.of(new SeatRow("A", 20), new SeatRow("B", 20)));
        return Section.reservedSeating("Cadeira Superior", map, twoTiers());
    }

    static EventDay draftDayOf(Event event) {
        return EventDay.draft(EventDayId.random(), event.id(), STARTS_AT);
    }

    static Instant afterSalesOpen(Duration duration) {
        return SCHEDULE.salesOpenAt().plus(duration);
    }
}
