package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** A reserva pela API, uma pessoa por vez. */
@InventoryIntegrationTest
class HoldApiIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    private HoldApi api;
    private final EventDayId eventDay = EventDayId.random();

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.oneRow(eventDay, 10));
    }

    @Test
    void reservesRequestedSeatsWithLockedPrice() {
        MvcTestResult result = api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"A2\"]");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(read(result, "$.obtained")).isEqualTo(List.of("A1", "A2"));
        assertThat(read(result, "$.partial")).isEqualTo(false);
        assertThat(read(result, "$.prices[*].price")).isEqualTo(List.of("300.00", "300.00"));
        assertThat(read(result, "$.total")).isEqualTo("600.00");
        assertThat(read(result, "$.status")).isEqualTo("ACTIVE");
    }

    @Test
    void secondBuyerGetsOnlyTheSeatsStillFree() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A3\", \"A4\"]");

        MvcTestResult result = api.reserve(eventDay, UUID.randomUUID(), "[\"A4\", \"A5\"]");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(read(result, "$.obtained")).isEqualTo(List.of("A5"));
        assertThat(read(result, "$.partial")).isEqualTo(true);
    }

    @Test
    void nothingFreeIsAConflict() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A6\"]");

        assertThat(api.reserve(eventDay, UUID.randomUUID(), "[\"A6\"]")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void unknownSeatIsABusinessRuleViolation() {
        MvcTestResult result = api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"Z99\"]");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.detail").toString()).contains("Z99");
    }

    /** Reservar e desistir sem parar serve para espiar o mapa: os dois contam, 20 por minuto. */
    @Test
    void reservingAndGivingUpOverAndOverIsLimited() {
        UUID buyer = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            MvcTestResult hold = api.reserve(eventDay, buyer, "[\"A1\"]");
            assertThat(hold).hasStatus(HttpStatus.CREATED);
            assertThat(api.release(HoldApi.holdId(hold), buyer)).hasStatus(HttpStatus.NO_CONTENT);
        }

        MvcTestResult refused = api.reserve(eventDay, buyer, "[\"A1\"]");

        assertThat(refused).hasStatus(HttpStatus.TOO_MANY_REQUESTS).containsHeader("Retry-After");
        assertThat(api.reserve(eventDay, UUID.randomUUID(), "[\"A1\"]")).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void missingTokenIsUnauthorized() {
        MvcTestResult result = mvc.post().uri("/event-days/" + eventDay.value() + "/holds")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"section\": \"Cadeira\", \"seats\": [\"A7\"]}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void missingIdempotencyKeyIsABadRequest() {
        MvcTestResult result = mvc.post().uri("/event-days/" + eventDay.value() + "/holds")
                .header("X-Admission-Token", StubQueue.admit(UUID.randomUUID(), eventDay.value()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"section\": \"Cadeira\", \"seats\": [\"A8\"]}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }
}
