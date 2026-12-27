package br.com.ingressos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Quem pode pegar mais ingressos numa sessão. */
class PurchaseLimitTest {

    private final PurchaseLimit limit = new PurchaseLimit(6);

    @ParameterizedTest
    @CsvSource({"0, 6", "4, 2", "5, 1"})
    void fitsUpToTheLimit(int taken, int requested) {
        assertThatCode(() -> limit.check(taken, requested)).doesNotThrowAnyException();
    }

    /** A última linha é de quem já tinha mais que isso quando o limite diminuiu. */
    @ParameterizedTest
    @CsvSource({"4, 3, 2", "6, 1, 0", "0, 7, 6", "8, 1, 0"})
    void beyondTheLimitSaysHowManyAreLeft(int taken, int requested, int remaining) {
        assertThatExceptionOfType(PurchaseLimitExceededException.class)
                .isThrownBy(() -> limit.check(taken, requested))
                .matches(e -> e.remaining() == remaining);
    }

    @Test
    void limitOfZeroIsRefused() {
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> new PurchaseLimit(0));
    }
}
