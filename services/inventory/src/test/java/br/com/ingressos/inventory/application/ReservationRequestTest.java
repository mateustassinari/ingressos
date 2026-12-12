package br.com.ingressos.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.shared.DomainRuleViolation;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReservationRequestTest {

    private final EventDayId eventDay = EventDayId.random();

    @Test
    void sameSeatsInAnyOrderAreTheSameRequest() {
        assertThat(ReservationService.fingerprint(request("Cadeira", "A1", "A2")))
                .isEqualTo(ReservationService.fingerprint(request("Cadeira", "A2", "A1")));
    }

    @Test
    void anotherSeatOrSectionIsAnotherRequest() {
        String original = ReservationService.fingerprint(request("Cadeira", "A1", "A2"));

        assertThat(ReservationService.fingerprint(request("Cadeira", "A1", "A3"))).isNotEqualTo(original);
        assertThat(ReservationService.fingerprint(request("Camarote", "A1", "A2"))).isNotEqualTo(original);
    }

    @Test
    void acceptsCommonKeyFormats() {
        assertThat(new IdempotencyKey(" 3f2b6c1e-8d4a-4f7e-9b1a-2c5d8e0f1a2b ").value())
                .isEqualTo("3f2b6c1e-8d4a-4f7e-9b1a-2c5d8e0f1a2b");
        assertThat(new IdempotencyKey("checkout:42_retry.1").value()).isEqualTo("checkout:42_retry.1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "com espaço", "acentuação", "x/y"})
    void rejectsInvalidKeys(String key) {
        assertThatThrownBy(() -> new IdempotencyKey(key)).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void rejectsKeysLongerThan100Characters() {
        assertThatThrownBy(() -> new IdempotencyKey("a".repeat(101))).isInstanceOf(DomainRuleViolation.class);
    }

    private SeatRequest request(String section, String... seats) {
        return new SeatRequest(eventDay, section, List.of(seats).stream().map(SeatLabel::parse).toList());
    }
}
