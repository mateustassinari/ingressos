package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** A reserva pela API, uma pessoa por vez: aqui até a estratégia ingênua acerta. */
@InventoryIntegrationTest
class HoldApiIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    private final EventDayId eventDay = EventDayId.random();

    @BeforeEach
    void registerStock() {
        stock.register(StockFixtures.oneRow(eventDay, 10));
    }

    @Test
    void reservesRequestedSeatsWithLockedPrice() {
        String body = reserve(UUID.randomUUID(), "[\"A1\", \"A2\"]", HttpStatus.CREATED);

        assertThat(read(body, "$.obtained")).isEqualTo(List.of("A1", "A2"));
        assertThat(read(body, "$.partial")).isEqualTo(false);
        assertThat(read(body, "$.lockedPrice")).isEqualTo("300.00");
        assertThat(read(body, "$.total")).isEqualTo("600.00");
    }

    @Test
    void secondBuyerGetsOnlyTheSeatsStillFree() {
        reserve(UUID.randomUUID(), "[\"A3\", \"A4\"]", HttpStatus.CREATED);

        String body = reserve(UUID.randomUUID(), "[\"A4\", \"A5\"]", HttpStatus.CREATED);

        assertThat(read(body, "$.obtained")).isEqualTo(List.of("A5"));
        assertThat(read(body, "$.partial")).isEqualTo(true);
    }

    @Test
    void nothingFreeIsAConflict() {
        reserve(UUID.randomUUID(), "[\"A6\"]", HttpStatus.CREATED);

        reserve(UUID.randomUUID(), "[\"A6\"]", HttpStatus.CONFLICT);
    }

    @Test
    void unknownSeatIsABusinessRuleViolation() {
        String body = reserve(UUID.randomUUID(), "[\"Z99\"]", HttpStatus.UNPROCESSABLE_CONTENT);

        assertThat(read(body, "$.detail").toString()).contains("Z99");
    }

    @Test
    void missingTokenIsUnauthorized() {
        MvcTestResult result = mvc.post().uri("/event-days/" + eventDay.value() + "/holds")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"section\": \"Cadeira\", \"seats\": [\"A7\"]}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private String reserve(UUID buyer, String seats, HttpStatus expected) {
        MvcTestResult result = mvc.post().uri("/event-days/" + eventDay.value() + "/holds")
                .header("X-Admission-Token", buyer.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"section\": \"Cadeira\", \"seats\": " + seats + "}")
                .exchange();
        assertThat(result).hasStatus(expected);
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object read(String json, String path) {
        return JsonPath.read(json, path);
    }
}
