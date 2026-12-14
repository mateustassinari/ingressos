package br.com.ingressos.principal.checkout.adapter.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.ingressos.principal.checkout.application.HoldGateway;
import br.com.ingressos.principal.checkout.application.HoldGatewayUnavailableException;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.shared.Money;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Cada resposta das rotas internas do Inventário, sem subir o Inventário. */
class HttpHoldGatewayTest {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://inventory");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final HttpHoldGateway gateway = new HttpHoldGateway(builder.build());
    private final UUID hold = UUID.randomUUID();
    private final UUID buyer = UUID.randomUUID();

    @Test
    void startedHoldBringsTheTotal() {
        server.expect(requestTo("http://inventory/internal/holds/" + hold + "/confirmation-start"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"buyerId\": \"" + buyer + "\"}"))
                .andRespond(withSuccess("{\"total\": \"600.00\", \"status\": \"AWAITING_CONFIRMATION\"}",
                        MediaType.APPLICATION_JSON));

        assertThat(gateway.startConfirmation(hold, new BuyerId(buyer)))
                .isEqualTo(new HoldGateway.Started(Money.of("600")));
    }

    @Test
    void conflictBecomesUnavailableWithTheHoldStatus() {
        server.expect(requestTo("http://inventory/internal/holds/" + hold + "/confirmation-start"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"title\": \"Reserva em outro estado\", \"holdStatus\": \"EXPIRED\"}"));

        assertThat(gateway.startConfirmation(hold, new BuyerId(buyer)))
                .isEqualTo(new HoldGateway.Unavailable("EXPIRED"));
    }

    @Test
    void notFoundBecomesUnavailable() {
        server.expect(requestTo("http://inventory/internal/holds/" + hold + "/confirmation-start"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(gateway.startConfirmation(hold, new BuyerId(buyer)))
                .isEqualTo(new HoldGateway.Unavailable("NOT_FOUND"));
    }

    @Test
    void confirmationConflictMeansTheHoldIsGone() {
        server.expect(requestTo("http://inventory/internal/holds/" + hold + "/confirmation"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"holdStatus\": \"AWAITING_CONFIRMATION\"}"));

        assertThat(gateway.confirm(hold)).isFalse();
    }

    @Test
    void confirmationOk() {
        server.expect(requestTo("http://inventory/internal/holds/" + hold + "/confirmation"))
                .andRespond(withSuccess("{\"total\": \"600.00\", \"status\": \"CONFIRMED\"}",
                        MediaType.APPLICATION_JSON));

        assertThat(gateway.confirm(hold)).isTrue();
    }

    @Test
    void serverErrorIsTemporary() {
        server.expect(requestTo("http://inventory/internal/holds/" + hold + "/payment-failure"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> gateway.releaseForFailedPayment(hold))
                .isInstanceOf(HoldGatewayUnavailableException.class);
    }
}
