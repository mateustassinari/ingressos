package br.com.ingressos.demo.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.ingressos.demo.application.Inventory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

/** Cada resposta do Inventário, sem subir o Inventário. */
class HttpInventoryTest {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final HttpInventory inventory = new HttpInventory(builder.build(), new SimulatedQueue(Clock.systemUTC()));
    private final UUID day = UUID.randomUUID();

    @Test
    void createdHoldIsAcceptedWithItsExpiry() {
        UUID id = UUID.randomUUID();
        String body = "{\"holdId\": \"" + id + "\", \"expiresAt\": \"2026-12-15T12:00:20Z\"}";
        server.expect(requestTo("http://inventory/event-days/" + day + "/holds"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Admission-Token", matchesPattern("[\\w-]+\\.[\\w-]+\\.[\\w-]+")))
                .andExpect(header("Idempotency-Key", matchesPattern("[0-9a-f-]{36}")))
                .andExpect(content().json("{\"section\": \"Plateia\", \"seats\": [\"A1\", \"A2\"]}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(body));

        Inventory.Hold hold = inventory.reserve(day, "Plateia", List.of("A1", "A2")).orElseThrow();

        assertThat(hold.id()).isEqualTo(id);
        assertThat(hold.expiresAt()).isEqualTo(Instant.parse("2026-12-15T12:00:20Z"));
    }

    @Test
    void takenSeatsAreARejectionNotAnError() {
        server.expect(requestTo("http://inventory/event-days/" + day + "/holds"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"title\": \"Assentos indisponíveis\"}"));

        assertThat(inventory.reserve(day, "Plateia", List.of("A1"))).isEmpty();
    }

    @Test
    void payingStartsAndConfirmsTheHoldForItsBuyer() {
        var hold = new Inventory.Hold(UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-12-15T12:00:20Z"));
        server.expect(requestTo("http://inventory/internal/holds/" + hold.id() + "/confirmation-start"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"buyerId\": \"" + hold.buyer() + "\"}"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://inventory/internal/holds/" + hold.id() + "/confirmation"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        inventory.pay(hold);

        server.verify();
    }

    @Test
    void serverErrorIsAnError() {
        server.expect(requestTo("http://inventory/event-days/" + day + "/holds")).andRespond(withServerError());

        assertThatThrownBy(() -> inventory.reserve(day, "Plateia", List.of("A1")))
                .isInstanceOf(HttpServerErrorException.class);
    }

    @Test
    void seatMapIsEmptyUntilTheStockArrives() {
        server.expect(requestTo("http://inventory/event-days/" + day + "/seat-map"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo("http://inventory/event-days/" + day + "/seat-map"))
                .andRespond(withSuccess("{\"sections\": []}", MediaType.APPLICATION_JSON));

        assertThat(inventory.seatMap(day)).isEmpty();
        assertThat(inventory.seatMap(day)).contains("{\"sections\": []}");
    }
}
