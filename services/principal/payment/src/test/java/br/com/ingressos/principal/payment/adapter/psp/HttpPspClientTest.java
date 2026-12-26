package br.com.ingressos.principal.payment.adapter.psp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.ingressos.principal.payment.application.PspClient;
import br.com.ingressos.principal.payment.application.PspUnavailableException;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** A tradução das respostas do PSP, sem subir o PSP. */
class HttpPspClientTest {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://psp");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final HttpPspClient client = new HttpPspClient(builder.build());

    @Test
    void chargeSendsTheKeyAndTheOrderAsReference() {
        UUID order = UUID.randomUUID();
        server.expect(requestTo("http://psp/charges"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Idempotency-Key", "order-1"))
                .andExpect(content().json("{\"reference\": \"" + order + "\", \"amountCents\": 60000}"))
                .andRespond(withSuccess("{\"id\": \"ch_1\", \"status\": \"PENDING\"}", MediaType.APPLICATION_JSON));

        assertThat(client.charge("order-1", order, 60_000))
                .isEqualTo(new PspClient.PspCharge("ch_1", PspPaymentStatus.PENDING));
    }

    @Test
    void translatesTheFinalStatuses() {
        server.expect(requestTo("http://psp/charges/ch_1"))
                .andRespond(withSuccess("{\"id\": \"ch_1\", \"status\": \"DECLINED\"}", MediaType.APPLICATION_JSON));

        assertThat(client.find("ch_1").status()).isEqualTo(PspPaymentStatus.DECLINED);
    }

    /** Um status novo do PSP não pode virar uma decisão errada: fica pendente até a próxima consulta. */
    @Test
    void unknownStatusStaysPending() {
        assertThat(HttpPspClient.status("UNDER_REVIEW")).isEqualTo(PspPaymentStatus.PENDING);
    }

    @Test
    void pingSaysWhetherThePspIsUp() {
        server.expect(requestTo("http://psp/health")).andRespond(withSuccess());
        server.expect(requestTo("http://psp/health")).andRespond(withServerError());

        assertThat(client.ping()).isTrue();
        assertThat(client.ping()).isFalse();
    }

    @Test
    void serverErrorIsTemporary() {
        server.expect(requestTo("http://psp/refunds")).andRespond(withServerError());

        assertThatThrownBy(() -> client.refund("order-1-refund", "ch_1", 60_000))
                .isInstanceOf(PspUnavailableException.class);
    }
}
