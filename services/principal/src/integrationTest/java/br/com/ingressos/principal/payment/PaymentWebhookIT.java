package br.com.ingressos.principal.payment;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.Login;
import br.com.ingressos.principal.PrincipalIntegrationTest;
import br.com.ingressos.principal.StubPspClient;
import br.com.ingressos.principal.identity.application.AccessTokens;
import br.com.ingressos.principal.payment.application.PaymentResultService;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * O resultado de uma cobrança pendente chegando do PSP: pelo webhook assinado, ou pela consulta quando o
 * webhook se perde. Nos dois casos, o pedido termina pago.
 */
@PrincipalIntegrationTest
class PaymentWebhookIT {

    /** O segredo padrão da máquina local, o mesmo do PSP falso. */
    private static final String SECRET = "local-dev-webhook-secret";

    @Autowired
    private AccessTokens tokens;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StubPspClient psp;

    @Autowired
    private PaymentResultService results;

    @Autowired
    private JdbcClient jdbc;

    private final UUID buyer = UUID.randomUUID();

    @AfterEach
    void approveAgain() {
        psp.respondWith(PspPaymentStatus.APPROVED);
    }

    @Test
    void signedWebhookFinishesThePendingOrder() {
        Pending order = pendingOrder();

        MvcTestResult hook = webhook(signedNow(event("evt_1-" + order.orderId(), order.paymentId(), "APPROVED")));

        assertThat(hook).hasStatus(HttpStatus.OK);
        assertThat(orderStatus(order.orderId())).isEqualTo("PAID");
    }

    @Test
    void declinedWebhookEndsTheOrderNotPaid() {
        Pending order = pendingOrder();

        webhook(signedNow(event("evt_2-" + order.orderId(), order.paymentId(), "DECLINED")));

        assertThat(orderStatus(order.orderId())).isEqualTo("NOT_PAID");
    }

    /** O PSP repete o aviso quando não recebe resposta: a segunda vez não muda nada. */
    @Test
    void repeatedWebhookIsHarmless() {
        Pending order = pendingOrder();
        String body = event("evt_3-" + order.orderId(), order.paymentId(), "APPROVED");

        assertThat(webhook(signedNow(body))).hasStatus(HttpStatus.OK);
        assertThat(webhook(signedNow(body))).hasStatus(HttpStatus.OK);

        assertThat(orderStatus(order.orderId())).isEqualTo("PAID");
        assertThat(jdbc.sql("SELECT count(*) FROM messaging.outbox WHERE message_key = :key AND event_type = 'OrderPaid'")
                .param("key", order.orderId()).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void forgedSignatureIsUnauthorized() {
        Pending order = pendingOrder();
        String body = event("evt_4-" + order.orderId(), order.paymentId(), "APPROVED");

        MvcTestResult hook = webhook(new Signed(body, "t=" + Instant.now().getEpochSecond() + ",v1=" + "0".repeat(64)));

        assertThat(hook).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(orderStatus(order.orderId())).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void missingSignatureIsUnauthorized() {
        MvcTestResult hook = mvc.post().uri("/payments/psp/webhook").contentType(MediaType.APPLICATION_JSON)
                .content(event("evt_5", "ch_x", "APPROVED")).exchange();

        assertThat(hook).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void webhookForAnUnknownPaymentIsIgnored() {
        assertThat(webhook(signedNow(event("evt_6", "ch_desconhecida", "APPROVED")))).hasStatus(HttpStatus.OK);
    }

    /** O webhook se perdeu: a consulta de segurança encontra a decisão no PSP. */
    @Test
    void pollingFindsTheResultOfALostWebhook() {
        Pending order = pendingOrder();
        psp.decide(order.paymentId(), PspPaymentStatus.APPROVED);

        assertThat(results.pollPending()).isPositive();

        assertThat(orderStatus(order.orderId())).isEqualTo("PAID");
    }

    private Pending pendingOrder() {
        psp.respondWith(PspPaymentStatus.PENDING);
        MvcTestResult placed = mvc.post().uri("/orders")
                .header("Authorization", Login.as(tokens, buyer))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"holdId\": \"" + UUID.randomUUID() + "\"}")
                .exchange();
        assertThat(read(placed, "$.status")).isEqualTo("AWAITING_PAYMENT");
        String orderId = read(placed, "$.orderId");
        String paymentId = jdbc.sql("SELECT payment_id FROM payment.psp_payment WHERE order_id = :id")
                .param("id", UUID.fromString(orderId)).query(String.class).single();
        return new Pending(orderId, paymentId);
    }

    private String orderStatus(String orderId) {
        return read(mvc.get().uri("/orders/" + orderId).header("Authorization", Login.as(tokens, buyer)).exchange(), "$.status");
    }

    private MvcTestResult webhook(Signed signed) {
        return mvc.post().uri("/payments/psp/webhook")
                .header("Psp-Signature", signed.header())
                .contentType(MediaType.APPLICATION_JSON)
                .content(signed.body())
                .exchange();
    }

    private static String event(String eventId, String paymentId, String status) {
        return "{\"eventId\":\"" + eventId + "\",\"paymentId\":\"" + paymentId + "\",\"reference\":\"x\",\"status\":\""
                + status + "\"}";
    }

    /** Assina como o PSP: calculado aqui, sem usar a classe que está sendo testada. */
    private static Signed signedNow(String body) {
        long now = Instant.now().getEpochSecond();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String hmac = HexFormat.of().formatHex(mac.doFinal((now + "." + body).getBytes(StandardCharsets.UTF_8)));
            return new Signed(body, "t=" + now + ",v1=" + hmac);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Pending(String orderId, String paymentId) {
    }

    private record Signed(String body, String header) {
    }
}
