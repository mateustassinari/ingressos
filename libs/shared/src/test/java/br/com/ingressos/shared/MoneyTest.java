package br.com.ingressos.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void createsFromReaisWithoutRoundingErrors() {
        assertThat(Money.of("0.10").plus(Money.of("0.20"))).isEqualTo(Money.of("0.30"));
        assertThat(Money.of("150").cents()).isEqualTo(15_000);
    }

    @Test
    void rejectsMoreThanTwoDecimalPlaces() {
        assertThatThrownBy(() -> Money.of("10.001")).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void rejectsNegativeAmount() {
        assertThatThrownBy(() -> Money.ofCents(-1)).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void comparesAmounts() {
        assertThat(Money.of("200").isGreaterThan(Money.of("150"))).isTrue();
        assertThat(Money.of("150").isGreaterThan(Money.of("150"))).isFalse();
    }

    @Test
    void plainStringHasTwoDecimalPlaces() {
        assertThat(Money.of("150").toPlainString()).isEqualTo("150.00");
    }

    @Test
    void formatsInReais() {
        assertThat(Money.of("1500.5")).hasToString("R$ 1.500,50");
    }
}
