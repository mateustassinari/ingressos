package br.com.ingressos.queue.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CallingPaceTest {

    private static final Instant OPENING = Instant.parse("2027-02-01T12:00:00Z");

    private final CallingPace pace = new CallingPace(5);

    @Test
    void firstCallTakesOneSecondOfPeople() {
        assertThat(pace.next(null, OPENING)).isEqualTo(new CallingPace.Turn(5, OPENING));
    }

    /** O intervalo entre as chamadas não muda o ritmo: a sobra de tempo vale para a próxima. */
    @ParameterizedTest
    @ValueSource(ints = {50, 130, 333, 1_000, 1_700})
    void paceIsTheSameWhateverTheInterval(int intervalMillis) {
        Instant spent = OPENING;
        int called = 0;
        Instant end = OPENING.plusSeconds(60);
        for (Instant now = OPENING; !now.isAfter(end); now = now.plusMillis(intervalMillis)) {
            CallingPace.Turn turn = pace.next(spent, now);
            called += turn.people();
            spent = turn.spentUntil();
        }
        assertThat(called).isBetween(290, 300);
    }

    @Test
    void longStopIsNotCaughtUpAllAtOnce() {
        var turn = pace.next(OPENING, OPENING.plus(Duration.ofMinutes(10)));

        assertThat(turn.people()).isEqualTo(10);
        assertThat(turn.spentUntil()).isEqualTo(OPENING.plus(Duration.ofMinutes(10)));
    }

    @Test
    void clockThatWentBackCallsNobody() {
        assertThat(pace.next(OPENING, OPENING.minusSeconds(5)).people()).isZero();
    }

    @Test
    void absurdPaceIsRefused() {
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> new CallingPace(0));
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> new CallingPace(1_001));
    }
}
