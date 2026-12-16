package br.com.ingressos.demo.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.ingressos.demo.application.SceneFailedException;
import br.com.ingressos.demo.application.SessionSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Os passos de publicação no catálogo, na ordem, sem subir o principal. */
class HttpCatalogTest {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://principal");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-15T15:30:00Z"), ZoneOffset.UTC);
    private final HttpCatalog catalog = new HttpCatalog(builder.build(), clock);
    private final UUID event = UUID.randomUUID();
    private final UUID day = UUID.randomUUID();

    private final SessionSpec spec = new SessionSpec("Show", "Plateia", List.of(new SessionSpec.Row("A", 8)),
            List.of(new SessionSpec.Tier("Lote 1", "140.00", 8), new SessionSpec.Tier("Lote 2", "180.00", null)));

    @Test
    void publishesTheSessionLikeAnOrganizer() {
        server.expect(requestTo("http://principal/events")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"name\": \"Show\"}"))
                .andRespond(withSuccess("{\"id\": \"" + event + "\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://principal/events/" + event + "/submission")).andRespond(withSuccess());
        server.expect(requestTo("http://principal/events/" + event + "/approval")).andRespond(withSuccess());
        server.expect(requestTo("http://principal/events/" + event + "/days"))
                .andExpect(content().json("{\"startsAt\": \"2027-03-15T21:00:00Z\"}"))
                .andRespond(withSuccess("{\"id\": \"" + day + "\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://principal/event-days/" + day + "/sections"))
                .andExpect(content().json("""
                        {"name": "Plateia", "mode": "RESERVED_SEATING", "seatRows": [{"label": "A", "seats": 8}],
                         "priceTiers": [{"name": "Lote 1", "price": "140.00", "maxQuantity": 8},
                                        {"name": "Lote 2", "price": "180.00"}]}
                        """, JsonCompareMode.STRICT))
                .andRespond(withSuccess());
        server.expect(requestTo("http://principal/event-days/" + day + "/publication"))
                .andExpect(content().json("""
                        {"waitingRoomOpensAt": "2027-01-14T11:00:00Z", "salesOpenAt": "2027-01-14T12:00:00Z"}
                        """))
                .andRespond(withSuccess());

        assertThat(catalog.publish(spec)).isEqualTo(day);
        server.verify();
    }

    @Test
    void principalDownStopsTheScene() {
        server.expect(requestTo("http://principal/events")).andRespond(withServerError());

        assertThatThrownBy(() -> catalog.publish(spec))
                .isInstanceOf(SceneFailedException.class)
                .hasMessageContaining("O principal não publicou a sessão");
    }
}
