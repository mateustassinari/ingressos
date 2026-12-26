package br.com.ingressos.fakepsp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** O PSP falso pela API, com um servidor HTTP de teste recebendo os webhooks. */
@SpringBootTest
@AutoConfigureMockMvc
class FakePspIT {

    private static final List<Received> webhooks = new CopyOnWriteArrayList<>();
    private static final HttpServer receiver = startReceiver();

    @Autowired
    private MockMvcTester mvc;

    @DynamicPropertySource
    static void webhookUrl(DynamicPropertyRegistry registry) {
        registry.add("fake-psp.webhook.url", () -> "http://localhost:" + receiver.getAddress().getPort() + "/hook");
        registry.add("fake-psp.webhook.secret", () -> "segredo");
    }

    @AfterEach
    void realisticAgain() {
        outage(false);
        behave("{\"decision\": \"APPROVED\", \"immediate\": false, \"webhookDelayMillis\": 2000, \"sendWebhook\": true}");
        webhooks.clear();
    }

    @AfterAll
    static void stopReceiver() {
        receiver.stop(0);
    }

    @Test
    void sameKeyReturnsTheSameCharge() {
        behave("{\"decision\": \"APPROVED\", \"immediate\": true, \"webhookDelayMillis\": 0, \"sendWebhook\": true}");

        String first = read(charge("key-1", "order-1"), "$.id");
        String again = read(charge("key-1", "order-1"), "$.id");

        assertThat(again).isEqualTo(first);
    }

    /** Derrubado, não cobra nem consulta; de volta, lembra das cobranças de antes. */
    @Test
    void outageStopsEverythingUntilItEnds() {
        behave("{\"decision\": \"APPROVED\", \"immediate\": true, \"webhookDelayMillis\": 0, \"sendWebhook\": true}");
        String id = read(charge("key-down", "order-down"), "$.id");
        assertThat(mvc.get().uri("/health")).hasStatus(HttpStatus.OK);

        outage(true);
        assertThat(mvc.get().uri("/health")).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(charge("key-other", "order-other")).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(mvc.get().uri("/charges/" + id)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);

        outage(false);
        assertThat(mvc.get().uri("/charges/" + id)).hasStatus(HttpStatus.OK);
        assertThat(read(charge("key-down", "order-down"), "$.id")).isEqualTo(id);
    }

    private void outage(boolean down) {
        assertThat(mvc.post().uri("/admin/outage").contentType(MediaType.APPLICATION_JSON)
                .content("{\"down\": " + down + "}")).hasStatus(HttpStatus.OK);
    }

    @Test
    void immediateDeclineAnswersRightAway() {
        behave("{\"decision\": \"DECLINED\", \"immediate\": true, \"webhookDelayMillis\": 0, \"sendWebhook\": true}");

        assertThat(read(charge("key-2", "order-2"), "$.status")).isEqualTo("DECLINED");
    }

    @Test
    void pendingChargeIsDecidedBySignedWebhook() {
        behave("{\"decision\": \"APPROVED\", \"immediate\": false, \"webhookDelayMillis\": 100, \"sendWebhook\": true}");

        MvcTestResult created = charge("key-3", "order-3");
        assertThat(read(created, "$.status")).isEqualTo("PENDING");
        String id = read(created, "$.id");

        await().atMost(Duration.ofSeconds(5)).until(() -> !webhooks.isEmpty());
        Received hook = webhooks.getFirst();
        assertThat(hook.body()).contains("\"paymentId\":\"" + id + "\"", "\"reference\":\"order-3\"",
                "\"status\":\"APPROVED\"");
        assertThat(hook.signature()).matches("t=\\d+,v1=[0-9a-f]{64}");
        assertThat(read(mvc.get().uri("/charges/" + id).exchange(), "$.status")).isEqualTo("APPROVED");
    }

    /** O webhook se perdeu: só a consulta mostra a decisão. */
    @Test
    void lostWebhookStillShowsTheDecisionOnQuery() {
        behave("{\"decision\": \"APPROVED\", \"immediate\": false, \"webhookDelayMillis\": 100, \"sendWebhook\": false}");

        String id = read(charge("key-4", "order-4"), "$.id");

        await().atMost(Duration.ofSeconds(5)).until(() ->
                "APPROVED".equals(read(mvc.get().uri("/charges/" + id).exchange(), "$.status")));
        assertThat(webhooks).isEmpty();
    }

    @Test
    void refundWithTheSameKeyIsTheSameRefund() {
        behave("{\"decision\": \"APPROVED\", \"immediate\": true, \"webhookDelayMillis\": 0, \"sendWebhook\": true}");
        String id = read(charge("key-5", "order-5"), "$.id");

        String first = read(refund("refund-1", id), "$.refundId");
        String again = read(refund("refund-1", id), "$.refundId");

        assertThat(again).isEqualTo(first);
    }

    @Test
    void unknownChargeIsNotFound() {
        assertThat(mvc.get().uri("/charges/ch_nao-existe").exchange()).hasStatus(HttpStatus.NOT_FOUND);
    }

    private MvcTestResult charge(String key, String reference) {
        return mvc.post().uri("/charges").header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reference\": \"" + reference + "\", \"amountCents\": 60000}").exchange();
    }

    private MvcTestResult refund(String key, String chargeId) {
        return mvc.post().uri("/refunds").header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"chargeId\": \"" + chargeId + "\", \"amountCents\": 60000}").exchange();
    }

    private void behave(String json) {
        assertThat(mvc.post().uri("/admin/behavior").contentType(MediaType.APPLICATION_JSON).content(json).exchange())
                .hasStatus(HttpStatus.OK);
    }

    private static String read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer startReceiver() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/hook", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                webhooks.add(new Received(body, exchange.getRequestHeaders().getFirst("Psp-Signature")));
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Received(String body, String signature) {
    }
}
