package br.com.ingressos.principal.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.Login;
import br.com.ingressos.principal.PrincipalIntegrationTest;
import br.com.ingressos.principal.StubHoldGateway;
import br.com.ingressos.principal.StubPspClient;
import br.com.ingressos.principal.checkout.api.PaymentResults;
import br.com.ingressos.principal.identity.application.AccessTokens;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** O Checkout pela API do principal: pedido, repetição, consulta, resultado tardio do PSP e eventos. */
@PrincipalIntegrationTest
class CheckoutApiIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StubPspClient psp;

    @Autowired
    private StubHoldGateway inventory;

    @Autowired
    private PaymentResults paymentResults;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private AccessTokens tokens;

    private final UUID buyer = UUID.randomUUID();
    private final UUID hold = UUID.randomUUID();

    @AfterEach
    void approveAgain() {
        psp.respondWith(PspPaymentStatus.APPROVED);
    }

    @Test
    void paidOrderPublishesOrderPaid() {
        MvcTestResult result = place(buyer, hold, "key-1");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(read(result, "$.status")).isEqualTo("PAID");
        assertThat(read(result, "$.amount")).isEqualTo("600.00");
        String orderId = read(result, "$.orderId").toString();
        assertThat(jdbc.sql("SELECT event_type FROM messaging.outbox WHERE message_key = :key")
                .param("key", orderId).query(String.class).list()).containsExactly("OrderPaid");
    }

    @Test
    void retryWithTheSameKeyReturnsTheSameOrder() {
        MvcTestResult first = place(buyer, hold, "key-1");
        MvcTestResult retry = place(buyer, hold, "key-1");

        assertThat(retry).hasStatus(HttpStatus.CREATED);
        assertThat(retry).hasHeader("Idempotent-Replayed", "true");
        assertThat(read(retry, "$.orderId")).isEqualTo(read(first, "$.orderId"));
    }

    @Test
    void anotherKeyForTheSameHoldIsAConflict() {
        place(buyer, hold, "key-1");

        assertThat(place(buyer, hold, "key-2")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void expiredHoldEndsNotPaid() {
        inventory.expire(hold);

        assertThat(read(place(buyer, hold, "key-1"), "$.status")).isEqualTo("NOT_PAID");
    }

    @Test
    void pendingPaymentFinishesWhenTheResultArrives() {
        psp.respondWith(PspPaymentStatus.PENDING);
        MvcTestResult placed = place(buyer, hold, "key-1");
        assertThat(read(placed, "$.status")).isEqualTo("AWAITING_PAYMENT");
        String orderId = read(placed, "$.orderId").toString();

        paymentResults.paymentApproved(UUID.fromString(orderId));

        assertThat(read(get(buyer, orderId), "$.status")).isEqualTo("PAID");
    }

    @Test
    void onlyTheBuyerSeesTheOrder() {
        String orderId = read(place(buyer, hold, "key-1"), "$.orderId").toString();

        assertThat(get(buyer, orderId)).hasStatus(HttpStatus.OK);
        assertThat(get(UUID.randomUUID(), orderId)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void orderWithoutLoginIsRefused() {
        MvcTestResult result = mvc.post().uri("/orders")
                .header("Idempotency-Key", "key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"holdId\": \"" + hold + "\"}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private MvcTestResult place(UUID buyerId, UUID holdId, String key) {
        return mvc.post().uri("/orders")
                .header("Authorization", Login.as(tokens, buyerId))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"holdId\": \"" + holdId + "\"}")
                .exchange();
    }

    private MvcTestResult get(UUID buyerId, String orderId) {
        return mvc.get().uri("/orders/" + orderId).header("Authorization", Login.as(tokens, buyerId)).exchange();
    }

    private static Object read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
