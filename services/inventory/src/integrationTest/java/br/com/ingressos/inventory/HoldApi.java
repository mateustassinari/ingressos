package br.com.ingressos.inventory;

import br.com.ingressos.inventory.domain.EventDayId;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Chamadas à API de reservas usadas nos testes, para cada teste dizer só o que importa. O comprador sempre tem o token
 * da sessão em que reservou por último.
 */
final class HoldApi {

    private final MockMvcTester mvc;
    private final Map<UUID, UUID> lastEventDay = new ConcurrentHashMap<>();

    HoldApi(MockMvcTester mvc) {
        this.mvc = mvc;
    }

    /** Reserva no setor "Cadeira". {@code seats} em JSON, por exemplo {@code ["A1", "A2"]}. */
    MvcTestResult reserve(EventDayId eventDay, UUID buyer, String idempotencyKey, String seats) {
        return post(eventDay, buyer, idempotencyKey, "{\"section\": \"Cadeira\", \"seats\": " + seats + "}");
    }

    /** Reserva com uma Idempotency-Key nova, como uma primeira tentativa. */
    MvcTestResult reserve(EventDayId eventDay, UUID buyer, String seats) {
        return reserve(eventDay, buyer, UUID.randomUUID().toString(), seats);
    }

    /** Reserva vagas no setor "Pista". */
    MvcTestResult reserveStanding(EventDayId eventDay, UUID buyer, String idempotencyKey, int quantity) {
        return post(eventDay, buyer, idempotencyKey, "{\"section\": \"Pista\", \"quantity\": " + quantity + "}");
    }

    MvcTestResult reserveStanding(EventDayId eventDay, UUID buyer, int quantity) {
        return reserveStanding(eventDay, buyer, UUID.randomUUID().toString(), quantity);
    }

    /** Reserva com o corpo escrito no teste. */
    MvcTestResult post(EventDayId eventDay, UUID buyer, String idempotencyKey, String body) {
        lastEventDay.put(buyer, eventDay.value());
        return mvc.post().uri("/event-days/" + eventDay.value() + "/holds")
                .header("X-Admission-Token", StubQueue.admit(buyer, eventDay.value()))
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    MvcTestResult release(UUID holdId, UUID buyer) {
        return release(holdId, buyer, lastEventDay.getOrDefault(buyer, UUID.randomUUID()));
    }

    MvcTestResult release(UUID holdId, UUID buyer, UUID eventDay) {
        return mvc.delete().uri("/holds/" + holdId)
                .header("X-Admission-Token", StubQueue.admit(buyer, eventDay))
                .exchange();
    }

    /** O Checkout inicia a confirmação, em nome do comprador. */
    MvcTestResult startConfirmation(UUID holdId, UUID buyer) {
        return mvc.post().uri("/internal/holds/" + holdId + "/confirmation-start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"buyerId\": \"" + buyer + "\"}")
                .exchange();
    }

    MvcTestResult confirm(UUID holdId) {
        return mvc.post().uri("/internal/holds/" + holdId + "/confirmation").exchange();
    }

    MvcTestResult paymentFailure(UUID holdId) {
        return mvc.post().uri("/internal/holds/" + holdId + "/payment-failure").exchange();
    }

    static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    static Object read(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    static UUID holdId(MvcTestResult result) {
        return UUID.fromString(read(result, "$.holdId").toString());
    }
}
