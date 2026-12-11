package br.com.ingressos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.shared.DomainRuleViolation;
import org.junit.jupiter.api.Test;

class SeatLabelTest {

    @Test
    void parsesRowAndNumber() {
        assertThat(SeatLabel.parse(" f12 ")).isEqualTo(new SeatLabel("F", 12));
        assertThat(SeatLabel.parse("AA3")).hasToString("AA3");
    }

    @Test
    void rejectsMalformedLabel() {
        assertThatThrownBy(() -> SeatLabel.parse("12F")).isInstanceOf(DomainRuleViolation.class);
        assertThatThrownBy(() -> SeatLabel.parse("F0")).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void ordersByRowThenNumber() {
        assertThat(SeatLabel.parse("B2")).isGreaterThan(SeatLabel.parse("A10"));
        assertThat(SeatLabel.parse("A2")).isLessThan(SeatLabel.parse("A10"));
    }
}
