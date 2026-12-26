package br.com.ingressos.principal.payment.adapter.psp;

import br.com.ingressos.principal.payment.application.PspCircuit;
import br.com.ingressos.principal.payment.application.PspClient;
import br.com.ingressos.principal.payment.application.PspUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.web.client.HttpClientErrorException;

/**
 * As chamadas ao PSP com um circuit breaker em volta (ADR 10). Ele abre pela proporção de falhas numa janela de tempo e
 * não fecha sozinho: quem decide a volta é o {@code PspHealthMonitor}, com um teste que não cobra ninguém. Se
 * fechasse sozinho, os compradores seriam o teste.
 */
public class CircuitBreakerPspClient implements PspClient, PspCircuit {

    /** Respostas que falam de um pedido, e não da saúde do PSP. Já um 401 ou 429 atinge todo mundo: conta como falha. */
    private static final Set<Integer> ABOUT_THE_REQUEST = Set.of(400, 404, 409, 422);
    private static final Duration UNTIL_CLOSED_BY_THE_MONITOR = Duration.ofDays(365);

    /**
     * Quando abrir.
     *
     * @param window a janela de tempo observada
     * @param minimumCalls com menos chamadas que isso na janela, nunca abre
     * @param failurePercentage a partir de que porcentagem de falhas abre
     */
    public record Opening(Duration window, int minimumCalls, int failurePercentage) {
    }

    private final PspClient psp;
    private final Supplier<Boolean> ping;
    private final CircuitBreaker breaker;

    public CircuitBreakerPspClient(PspClient psp, Supplier<Boolean> ping, Opening opening, Clock clock) {
        this.psp = psp;
        this.ping = ping;
        this.breaker = CircuitBreaker.of("psp", CircuitBreakerConfig.custom()
                .slidingWindow((int) opening.window().toSeconds(), opening.minimumCalls(), SlidingWindowType.TIME_BASED)
                .failureRateThreshold(opening.failurePercentage())
                .recordException(CircuitBreakerPspClient::isOutage)
                .waitDurationInOpenState(UNTIL_CLOSED_BY_THE_MONITOR)
                .clock(clock)
                .build());
    }

    @Override
    public PspCharge charge(String idempotencyKey, UUID orderId, long amountCents) {
        return call(() -> psp.charge(idempotencyKey, orderId, amountCents));
    }

    @Override
    public PspCharge find(String paymentId) {
        return call(() -> psp.find(paymentId));
    }

    @Override
    public void refund(String idempotencyKey, String paymentId, long amountCents) {
        call(() -> {
            psp.refund(idempotencyKey, paymentId, amountCents);
            return true;
        });
    }

    @Override
    public boolean isOpen() {
        return breaker.getState() == State.OPEN;
    }

    @Override
    public void open() {
        if (!isOpen()) {
            breaker.transitionToOpenState();
        }
    }

    @Override
    public void close() {
        if (isOpen()) {
            breaker.transitionToClosedState();
        }
    }

    @Override
    public boolean probe() {
        return ping.get();
    }

    private <T> T call(Supplier<T> call) {
        try {
            return breaker.executeSupplier(call);
        } catch (CallNotPermittedException e) {
            throw new PspUnavailableException("PSP fora do ar: a chamada nem foi feita", e);
        }
    }

    private static boolean isOutage(Throwable failure) {
        return !(failure.getCause() instanceof HttpClientErrorException answer
                && ABOUT_THE_REQUEST.contains(answer.getStatusCode().value()));
    }
}
