package br.com.ingressos.queue.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class AvailabilityTest {

    @Test
    void noneNowIsNotSoldOutWhileSomeMayReturn() {
        var allHeld = new Availability(0, 300);

        assertThat(allHeld.noneNow()).isTrue();
        assertThat(allHeld.soldOut()).isFalse();
        assertThat(allHeld.peopleWithAChance(3)).isEqualTo(900);
        assertThat(new Availability(0, 0).soldOut()).isTrue();
        assertThat(new Availability(1, 0).noneNow()).isFalse();
    }

    @Test
    void negativeNumbersAreRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Availability(-1, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new Availability(0, -1));
    }
}
