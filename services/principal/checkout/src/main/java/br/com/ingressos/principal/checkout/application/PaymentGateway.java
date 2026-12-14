package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.shared.Money;

/**
 * Porta: cobrar e estornar no PSP. A Idempotency-Key vai em toda chamada: repetir a cobrança com a
 * mesma chave nunca cobra duas vezes. Falha passageira vira {@link PaymentGatewayUnavailableException}.
 */
public interface PaymentGateway {

    Charge charge(String idempotencyKey, Money amount);

    void refund(String paymentId, String idempotencyKey, Money amount);

    /** O resultado da cobrança; {@code PENDING} se o PSP ainda vai decidir. */
    record Charge(String paymentId, Result result) {
    }

    enum Result {
        APPROVED,
        DECLINED,
        PENDING
    }
}
