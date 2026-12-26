package br.com.ingressos.queue.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** De 1 pessoa por segundo até 5, um degrau a cada 10 segundos. */
class CallingRampTest {

    private static final Instant RESUMED = Instant.parse("2027-02-01T12:00:00Z");
    private static final CallingPace NORMAL = new CallingPace(5);

    private final CallingRamp ramp = new CallingRamp(1, 1, Duration.ofSeconds(10));

    @ParameterizedTest
    @CsvSource({"0,1", "9,1", "10,2", "39,4", "40,5", "41,5", "100000000,5"})
    void paceGoesUpOneStepAtATime(long secondsAfterReturn, int peoplePerSecond) {
        assertThat(ramp.paceAt(NORMAL, RESUMED, RESUMED.plusSeconds(secondsAfterReturn)).peoplePerSecond())
                .isEqualTo(peoplePerSecond);
    }

    @Test
    void withoutAPauseThePaceIsNormal() {
        assertThat(ramp.paceAt(NORMAL, null, RESUMED)).isEqualTo(NORMAL);
    }

    @Test
    void rampNeverGoesAboveTheNormalPace() {
        var steep = new CallingRamp(50, 50, Duration.ofSeconds(10));

        assertThat(steep.paceAt(NORMAL, RESUMED, RESUMED)).isEqualTo(NORMAL);
    }

    @Test
    void rampThatDoesNotGoUpIsRefused() {
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new CallingRamp(1, 0, Duration.ofSeconds(10)));
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new CallingRamp(1, 1, Duration.ZERO));
    }
}
