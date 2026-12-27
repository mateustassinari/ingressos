package br.com.ingressos.queue.adapter.verification;

import br.com.ingressos.queue.application.HumanVerification;
import br.com.ingressos.queue.application.HumanVerificationUnavailableException;
import br.com.ingressos.queue.application.VerificationTokenExpiredException;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * A verificação humana do Cloudflare Turnstile (ADR 7). Só uma recusa clara do token faz a pessoa perder o lugar: tudo
 * o que pode ser queda da Cloudflare, erro nosso ou token vencido deixa a posição pendente.
 */
public final class TurnstileHumanVerification implements HumanVerification {

    private static final Logger LOG = LoggerFactory.getLogger(TurnstileHumanVerification.class);

    private static final int ATTEMPTS = 2;
    private static final Set<String> WRONG_SECRET = Set.of("invalid-input-secret", "missing-input-secret");
    private static final Set<String> REFUSED = Set.of("invalid-input-response", "missing-input-response");
    /** Vencido ou já conferido. A Fila só confere cada token uma vez; então, aqui, quer dizer vencido. */
    private static final String EXPIRED = "timeout-or-duplicate";
    private static final String INTERNAL_ERROR = "internal-error";

    private final RestClient cloudflare;
    private final String secret;
    private final Set<String> hostnames;
    private final CircuitBreaker breaker;

    /**
     * @param cloudflare com o endereço da conferência e os timeouts já definidos
     * @param hostnames os endereços do nosso site; um token gerado em outro não vale
     * @param breaker conta como falha só o que atinge todo mundo, nunca o que depende do token
     */
    public TurnstileHumanVerification(RestClient cloudflare, String secret, Set<String> hostnames,
            CircuitBreaker breaker) {
        this.cloudflare = cloudflare;
        this.secret = secret;
        this.hostnames = Set.copyOf(hostnames);
        this.breaker = breaker;
    }

    @Override
    public boolean isHuman(String token) {
        Answer answer = askWithRetry(token);
        if (answer.success()) {
            if (answer.hostname() == null || !hostnames.contains(answer.hostname())) {
                throw new HumanVerificationUnavailableException("Token gerado em '" + answer.hostname()
                        + "', que não está em TURNSTILE_HOSTNAMES", null);
            }
            return true;
        }
        if (answer.has(REFUSED)) {
            return false;
        }
        if (answer.has(Set.of(EXPIRED))) {
            throw new VerificationTokenExpiredException();
        }
        throw new HumanVerificationUnavailableException("Resposta inesperada do Turnstile: " + answer.errorCodes(), null);
    }

    /** A mesma chave nas duas tentativas: se a primeira foi conferida e a resposta se perdeu, a segunda não é repetição. */
    private Answer askWithRetry(String token) {
        var idempotencyKey = UUID.randomUUID();
        for (int attempt = 1;; attempt++) {
            try {
                return breaker.executeSupplier(() -> ask(token, idempotencyKey));
            } catch (CallNotPermittedException e) {
                throw new HumanVerificationUnavailableException("Turnstile fora do ar: a chamada nem foi feita", e);
            } catch (HumanVerificationUnavailableException e) {
                if (attempt == ATTEMPTS) {
                    throw e;
                }
            }
        }
    }

    /** @throws HumanVerificationUnavailableException se o problema atinge todo mundo, e não só este token */
    private Answer ask(String token, UUID idempotencyKey) {
        Answer answer;
        try {
            answer = cloudflare.post()
                    .body(Map.of("secret", secret, "response", token, "idempotency_key", idempotencyKey.toString()))
                    .retrieve()
                    // Segredo errado vem como 400, com o motivo no corpo.
                    .onStatus(TurnstileHumanVerification::hasReasonInTheBody, (request, response) -> { })
                    .body(Answer.class);
        } catch (RestClientException e) {
            throw new HumanVerificationUnavailableException("Turnstile indisponível: " + e.getMessage(), e);
        }
        if (answer == null) {
            throw new HumanVerificationUnavailableException("O Turnstile respondeu sem corpo", null);
        }
        if (answer.has(WRONG_SECRET)) {
            // Erro nosso: a Cloudflare recusaria todos os tokens, e a fila inteira perderia o lugar.
            LOG.error("O Turnstile não aceitou a chave secreta. Confira TURNSTILE_SECRET_KEY: ninguém será verificado");
            throw new HumanVerificationUnavailableException("Chave secreta do Turnstile inválida", null);
        }
        if (answer.has(Set.of(INTERNAL_ERROR))) {
            throw new HumanVerificationUnavailableException("Erro interno do Turnstile", null);
        }
        return answer;
    }

    private static boolean hasReasonInTheBody(HttpStatusCode status) {
        return status.isSameCodeAs(HttpStatus.BAD_REQUEST);
    }

    /** Só o que usamos da resposta. */
    record Answer(boolean success, @Nullable String hostname,
            @JsonProperty("error-codes") @Nullable List<String> errorCodes) {

        boolean has(Set<String> codes) {
            return errorCodes != null && errorCodes.stream().anyMatch(codes::contains);
        }
    }
}
