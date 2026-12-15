package br.com.ingressos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HoldTest {

    private static final Instant EXPIRES = Instant.parse("2027-02-01T12:10:00Z");

    private final SeatRequest fourSeats = new SeatRequest(EventDayId.random(), "Cadeira",
            List.of(SeatLabel.parse("F10"), SeatLabel.parse("F11"), SeatLabel.parse("F12"), SeatLabel.parse("F13")));

    @Test
    void partialWhenSomeSeatsWereTaken() {
        Hold hold = hold(List.of(SeatLabel.parse("F12"), SeatLabel.parse("F10"), SeatLabel.parse("F11")));

        assertThat(hold.isPartial()).isTrue();
        assertThat(hold.obtained()).extracting(SeatLabel::toString).containsExactly("F10", "F11", "F12");
        assertThat(hold.total()).isEqualTo(Money.of("900"));
    }

    @Test
    void completeWhenAllSeatsWereObtained() {
        assertThat(hold(fourSeats.seats()).isPartial()).isFalse();
    }

    @Test
    void needsAtLeastOneSeat() {
        assertThatThrownBy(() -> hold(List.of())).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void cannotContainSeatsThatWereNotRequested() {
        assertThatThrownBy(() -> hold(List.of(SeatLabel.parse("A1")))).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void requestLimitsSeatCountAndRepetition() {
        var tooMany = List.of(SeatLabel.parse("A1"), SeatLabel.parse("A2"), SeatLabel.parse("A3"),
                SeatLabel.parse("A4"), SeatLabel.parse("A5"), SeatLabel.parse("A6"), SeatLabel.parse("A7"));

        assertThatThrownBy(() -> new SeatRequest(EventDayId.random(), "Cadeira", tooMany))
                .isInstanceOf(DomainRuleViolation.class);
        assertThatThrownBy(() -> new SeatRequest(EventDayId.random(), "Cadeira",
                List.of(SeatLabel.parse("A1"), SeatLabel.parse("a1"))))
                .isInstanceOf(DomainRuleViolation.class);
    }

    /** Cada assento da reserva tem o próprio preço: quem atravessa a virada paga cada um pelo lote dele. */
    @Test
    void totalAddsEachSeatPrice() {
        Hold hold = new Hold(HoldId.random(), BuyerId.random(), fourSeats, List.of(
                new PricedSeat(SeatLabel.parse("F10"), Money.of("150")),
                new PricedSeat(SeatLabel.parse("F11"), Money.of("150")),
                new PricedSeat(SeatLabel.parse("F12"), Money.of("200"))), EXPIRES, HoldStatus.ACTIVE);

        assertThat(hold.total()).isEqualTo(Money.of("500"));
    }

    private Hold hold(List<SeatLabel> obtained) {
        return new Hold(HoldId.random(), BuyerId.random(), fourSeats,
                obtained.stream().map(seat -> new PricedSeat(seat, Money.of("300"))).toList(), EXPIRES,
                HoldStatus.ACTIVE);
    }
}
