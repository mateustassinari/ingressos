package br.com.ingressos.queue.adapter.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.ingressos.queue.application.HumanVerificationUnavailableException;
import br.com.ingressos.queue.application.VerificationTokenExpiredException;
import com.jayway.jsonpath.JsonPath;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

/** O que cada resposta da Cloudflare faz com o lugar da pessoa. As respostas são as que ela dá de verdade. */
class TurnstileHumanVerificationTest {

    private static final String APPROVED = """
            {"success": true, "error-codes": [], "hostname": "ingressos.example", "challenge_ts": "2026-12-27T12:02:22.081Z"}
            """;

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://cloudflare/siteverify");
    private final MockRestServiceServer cloudflare = MockRestServiceServer.bindTo(builder).build();
    private final CircuitBreaker breaker = CircuitBreaker.ofDefaults("turnstile");
    private final TurnstileHumanVerification verification = new TurnstileHumanVerification(builder.build(), "segredo",
            Set.of("ingressos.example", "www.ingressos.example"), breaker);

    @Test
    void approvedTokenIsHuman() {
        cloudflare.expect(jsonPath("$.secret").value("segredo"))
                .andExpect(jsonPath("$.response").value("token-ana"))
                .andRespond(json(APPROVED));

        assertThat(verification.isHuman("token-ana")).isTrue();
        cloudflare.verify();
    }

    /** O endereço da pessoa é opcional para a Cloudflare, e não vai. */
    @Test
    void onlyTheTokenGoesToCloudflare() {
        List<Map<String, Object>> sent = new ArrayList<>();
        cloudflare.expect(anything()).andRespond(recording(sent, json(APPROVED)));

        verification.isHuman("token-ana");

        assertThat(sent).singleElement().satisfies(body -> assertThat(body)
                .containsOnlyKeys("secret", "response", "idempotency_key"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid-input-response", "missing-input-response"})
    void refusedTokenIsNotHuman(String code) {
        cloudflare.expect(anything()).andRespond(json(refusal(code)));

        assertThat(verification.isHuman("robô")).isFalse();
    }

    @Test
    void expiredTokenSaysNothingAboutThePerson() {
        cloudflare.expect(anything()).andRespond(json(refusal("timeout-or-duplicate")));

        assertThatExceptionOfType(VerificationTokenExpiredException.class)
                .isThrownBy(() -> verification.isHuman("token-ana"));
    }

    /** Aprovado, mas gerado em outro site; ou nós erramos a configuração. Nos dois casos, não passa nem perde o lugar. */
    @ParameterizedTest
    @ValueSource(strings = {"\"outro.example\"", "\"ingressos.example.outro.example\"", "null"})
    void tokenFromAnotherSiteIsNotAccepted(String hostname) {
        cloudflare.expect(anything())
                .andRespond(json("{\"success\": true, \"error-codes\": [], \"hostname\": " + hostname + "}"));

        assertUnavailable();
    }

    /** Erro nosso: não pode derrubar a fila inteira. */
    @Test
    void wrongSecretKeepsEveryonesPlace() {
        cloudflare.expect(ExpectedCount.manyTimes(), anything()).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON).body(refusal("invalid-input-secret")));

        assertThatThrownBy(() -> verification.isHuman("token-ana"))
                .isInstanceOf(HumanVerificationUnavailableException.class)
                .hasMessageContaining("Chave secreta")
                .hasMessageNotContaining("segredo");
        assertThat(failures()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 429, 500, 503})
    void errorStatusKeepsThePlace(int status) {
        cloudflare.expect(ExpectedCount.twice(), anything()).andRespond(withStatus(HttpStatus.valueOf(status)));

        assertUnavailable();
        cloudflare.verify();
        assertThat(failures()).isEqualTo(2);
    }

    @Test
    void answerWeDoNotKnowKeepsThePlace() {
        cloudflare.expect(anything()).andRespond(json(refusal("something-new")));

        assertUnavailable();
    }

    /** A primeira pode ter sido conferida: com outra chave, a segunda pareceria um token repetido. */
    @Test
    void retriesOnceWithTheSameKey() {
        List<Map<String, Object>> sent = new ArrayList<>();
        cloudflare.expect(anything()).andRespond(recording(sent, withException(new IOException("caiu"))));
        cloudflare.expect(anything()).andRespond(recording(sent, json(APPROVED)));

        assertThat(verification.isHuman("token-ana")).isTrue();

        assertThat(sent).hasSize(2);
        assertThat(sent.getFirst()).isEqualTo(sent.getLast());
    }

    @Test
    void internalErrorIsRetried() {
        cloudflare.expect(anything()).andRespond(json(refusal("internal-error")));
        cloudflare.expect(anything()).andRespond(json(APPROVED));

        assertThat(verification.isHuman("token-ana")).isTrue();
    }

    @Test
    void eachVerificationHasItsOwnKey() {
        List<Map<String, Object>> sent = new ArrayList<>();
        cloudflare.expect(ExpectedCount.twice(), anything()).andRespond(recording(sent, json(APPROVED)));

        verification.isHuman("token-ana");
        verification.isHuman("token-bia");

        assertThat(sent.getFirst().get("idempotency_key")).isNotEqualTo(sent.getLast().get("idempotency_key"));
    }

    /** Senão, um robô mandando lixo desligaria a verificação de todos. */
    @ParameterizedTest
    @ValueSource(strings = {"invalid-input-response", "timeout-or-duplicate", "bad-request", "something-new"})
    void badTokensDoNotCountAsAnOutage(String code) {
        cloudflare.expect(anything()).andRespond(json(refusal(code)));

        try {
            verification.isHuman("lixo");
        } catch (HumanVerificationUnavailableException | VerificationTokenExpiredException e) {
            // O que importa aqui é só a contagem.
        }

        assertThat(failures()).isZero();
    }

    private void assertUnavailable() {
        assertThatExceptionOfType(HumanVerificationUnavailableException.class)
                .isThrownBy(() -> verification.isHuman("token-ana"));
    }

    private int failures() {
        return breaker.getMetrics().getNumberOfFailedCalls();
    }

    private static String refusal(String code) {
        return "{\"success\": false, \"error-codes\": [\"" + code + "\"], \"messages\": []}";
    }

    private static ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private static ResponseCreator recording(List<Map<String, Object>> sent, ResponseCreator answer) {
        return request -> {
            sent.add(JsonPath.<Map<String, Object>>read(((MockClientHttpRequest) request).getBodyAsString(), "$"));
            return answer.createResponse(request);
        };
    }
}
