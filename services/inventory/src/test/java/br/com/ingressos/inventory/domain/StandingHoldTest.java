package br.com.ingressos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StandingHoldTest {

    private final StandingRequest three = new StandingRequest(EventDayId.random(), "Pista", 3);

    @Test
    void addsUpThePriceOfEachPlace() {
        Hold hold = hold(List.of(Money.ofCents(10_000), Money.ofCents(15_000), Money.ofCents(15_000)));

        assertThat(hold.total()).isEqualTo(Money.ofCents(40_000));
        assertThat(hold.quantity()).isEqualTo(3);
        assertThat(hold.isPartial()).isFalse();
        assertThat(hold.obtained()).isEmpty();
    }

    @Test
    void fewerPlacesThanRequestedIsPartial() {
        assertThat(hold(List.of(Money.ofCents(10_000))).isPartial()).isTrue();
    }

    @Test
    void neverHoldsNothingNorMoreThanRequested() {
        assertThatThrownBy(() -> hold(List.of())).isInstanceOf(DomainRuleViolation.class);
        Money price = Money.ofCents(10_000);
        assertThatThrownBy(() -> hold(List.of(price, price, price, price))).isInstanceOf(DomainRuleViolation.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 7})
    void requestHasOneToSixPlaces(int quantity) {
        assertThatThrownBy(() -> new StandingRequest(EventDayId.random(), "Pista", quantity))
                .isInstanceOf(DomainRuleViolation.class);
    }

    private Hold hold(List<Money> prices) {
        return Hold.standing(HoldId.random(), BuyerId.random(), three, prices, Instant.now(), HoldStatus.ACTIVE);
    }
}
