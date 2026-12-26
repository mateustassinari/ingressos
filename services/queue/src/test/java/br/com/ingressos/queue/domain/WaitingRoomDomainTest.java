package br.com.ingressos.queue.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WaitingRoomDomainTest {

    private static final Instant NOW = Instant.parse("2027-02-01T11:00:00Z");
    private static final Duration ABANDONED = Duration.ofSeconds(15);

    @Test
    void roomOpensAtTheExactInstant() {
        var room = new WaitingRoom(new EventDayId(UUID.randomUUID()), NOW, NOW.plusSeconds(3600));

        assertThat(room.isOpen(NOW.minusMillis(1))).isFalse();
        assertThat(room.isOpen(NOW)).isTrue();
        assertThatExceptionOfType(DomainRuleViolation.class)
                .isThrownBy(() -> new WaitingRoom(room.eventDayId(), NOW, NOW));
    }

    @Test
    void onlyAPendingPositionWithoutVerificationInProgressNeedsOne() {
        assertThat(position(PositionStatus.PENDING, null).needsVerification(NOW, ABANDONED)).isTrue();
        assertThat(position(PositionStatus.PENDING, NOW.minusSeconds(15)).needsVerification(NOW, ABANDONED)).isFalse();
        assertThat(position(PositionStatus.PENDING, NOW.minusSeconds(16)).needsVerification(NOW, ABANDONED)).isTrue();
        assertThat(position(PositionStatus.WAITING, null).needsVerification(NOW, ABANDONED)).isFalse();
        assertThat(position(PositionStatus.DROPPED, null).needsVerification(NOW, ABANDONED)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"0, 5", "999, 5", "1000, 10", "9999, 10", "10000, 15", "500000, 15"})
    void whoIsFartherAsksLessOften(long ahead, long seconds) {
        assertThat(PollingInterval.forPeopleAhead(ahead)).hasSeconds(seconds);
    }

    private static QueuePosition position(PositionStatus status, Instant verifyingSince) {
        return new QueuePosition(PositionId.random(), new EventDayId(UUID.randomUUID()),
                new AccountId(UUID.randomUUID()), 1, null, status, verifyingSince, NOW, false, null, null, null);
    }
}
