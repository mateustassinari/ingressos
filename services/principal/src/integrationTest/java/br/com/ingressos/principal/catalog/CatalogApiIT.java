package br.com.ingressos.principal.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.PrincipalIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** O catálogo de ponta a ponta: HTTP, casos de uso, domínio, JPA e Postgres de verdade. */
@PrincipalIntegrationTest
class CatalogApiIT {

    private static final String ORGANIZATION = "11111111-1111-1111-1111-111111111111";

    @Autowired
    private MockMvcTester mvc;

    @Test
    void producerSetsUpAndPublishesAnEventDay() {
        String eventId = createApprovedEvent("Show da Banda");
        String dayId = createDay(eventId, "2030-03-20T21:00:00Z");

        post("/event-days/" + dayId + "/sections", """
                {"name": "Pista", "mode": "GENERAL_ADMISSION", "capacity": 5000,
                 "priceTiers": [
                   {"name": "Lote 1", "price": "150.00", "maxQuantity": 1000},
                   {"name": "Lote 2", "price": "200.00"}]}
                """, HttpStatus.OK);
        post("/event-days/" + dayId + "/sections", """
                {"name": "Cadeira Superior", "mode": "RESERVED_SEATING",
                 "seatRows": [{"label": "A", "seats": 20}, {"label": "B", "seats": 20}],
                 "priceTiers": [{"name": "Lote único", "price": "300"}]}
                """, HttpStatus.OK);

        String published = post("/event-days/" + dayId + "/publication", """
                {"waitingRoomOpensAt": "2030-02-01T11:00:00Z", "salesOpenAt": "2030-02-01T12:00:00Z"}
                """, HttpStatus.OK);

        assertThat(read(published, "$.status")).isEqualTo("PUBLISHED");
        assertThat(read(published, "$.sections[0].priceTiers[1].price")).isEqualTo("200.00");
        assertThat(read(published, "$.sections[1].capacity").toString()).isEqualTo("40");
        assertThat(read(published, "$.sections[1].seatRows[1].label")).isEqualTo("B");

        String reloaded = get("/events/" + eventId + "/days", HttpStatus.OK);
        assertThat(read(reloaded, "$[0].salesOpenAt")).isEqualTo("2030-02-01T12:00:00Z");
    }

    @Test
    void publishingWithoutApprovalIsABusinessRuleViolation() {
        String eventId = createEvent("Ainda em rascunho");
        String dayId = createDay(eventId, "2030-03-20T21:00:00Z");
        post("/event-days/" + dayId + "/sections", """
                {"name": "Pista", "mode": "GENERAL_ADMISSION", "capacity": 100,
                 "priceTiers": [{"name": "Lote único", "price": "100"}]}
                """, HttpStatus.OK);

        String problem = post("/event-days/" + dayId + "/publication", """
                {"waitingRoomOpensAt": "2030-02-01T11:00:00Z", "salesOpenAt": "2030-02-01T12:00:00Z"}
                """, HttpStatus.UNPROCESSABLE_CONTENT);

        assertThat(read(problem, "$.title")).isEqualTo("Regra de negócio violada");
        assertThat(read(problem, "$.detail").toString()).contains("aprovado");
    }

    @Test
    void rejectionReturnsEventToDraftWithReason() {
        String eventId = createEvent("Show sem classificação");
        post("/events/" + eventId + "/submission", "", HttpStatus.OK);

        String rejected = post("/events/" + eventId + "/rejection",
                "{\"reason\": \"Faltou a classificação etária\"}", HttpStatus.OK);

        assertThat(read(rejected, "$.status")).isEqualTo("DRAFT");
        assertThat(read(rejected, "$.rejectionReason")).isEqualTo("Faltou a classificação etária");
    }

    @Test
    void priceThatDoesNotIncreaseIsRejected() {
        String dayId = createDay(createEvent("Show"), "2030-03-20T21:00:00Z");

        String problem = post("/event-days/" + dayId + "/sections", """
                {"name": "Pista", "mode": "GENERAL_ADMISSION", "capacity": 100,
                 "priceTiers": [
                   {"name": "Lote 1", "price": "150.00", "maxQuantity": 50},
                   {"name": "Lote 2", "price": "150.00"}]}
                """, HttpStatus.UNPROCESSABLE_CONTENT);

        assertThat(read(problem, "$.detail").toString()).contains("precisa subir");
    }

    @Test
    void unknownEventIsNotFound() {
        get("/events/00000000-0000-0000-0000-000000000000", HttpStatus.NOT_FOUND);
    }

    @Test
    void missingRequiredFieldIsABadRequest() {
        post("/events", "{\"organizationId\": \"" + ORGANIZATION + "\"}", HttpStatus.BAD_REQUEST);
    }

    @Test
    void apiDocumentationIsPublished() {
        String docs = get("/v3/api-docs", HttpStatus.OK);

        assertThat(docs).contains("/events/{id}/approval", "/event-days/{id}/publication");
    }

    private String createApprovedEvent(String name) {
        String id = createEvent(name);
        post("/events/" + id + "/submission", "", HttpStatus.OK);
        post("/events/" + id + "/approval", "", HttpStatus.OK);
        return id;
    }

    private String createEvent(String name) {
        String body = post("/events", "{\"organizationId\": \"" + ORGANIZATION + "\", \"name\": \"" + name + "\"}",
                HttpStatus.CREATED);
        return read(body, "$.id").toString();
    }

    private String createDay(String eventId, String startsAt) {
        String body = post("/events/" + eventId + "/days", "{\"startsAt\": \"" + startsAt + "\"}", HttpStatus.CREATED);
        return read(body, "$.id").toString();
    }

    private String post(String uri, String json, HttpStatus expected) {
        var request = mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON);
        if (!json.isEmpty()) {
            request = request.content(json);
        }
        return bodyOf(request.exchange(), expected);
    }

    private String get(String uri, HttpStatus expected) {
        return bodyOf(mvc.get().uri(uri).exchange(), expected);
    }

    private static String bodyOf(MvcTestResult result, HttpStatus expected) {
        assertThat(result).hasStatus(expected);
        try {
            return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object read(String json, String path) {
        return JsonPath.read(json, path);
    }
}
