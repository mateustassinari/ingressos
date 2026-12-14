package br.com.ingressos.principal.checkout.api;

import br.com.ingressos.shared.Money;
import java.util.UUID;

/**
 * O que o Checkout precisa de um meio de pagamento: cobrar e estornar. Fica no {@code api} porque quem
 * implementa é outro módulo (Pagamento), que também avisa o resultado pela {@link PaymentResults}; assim
 * só o Pagamento depende do Checkout, e não o contrário.
 *
 * <p>A Idempotency-Key vai em toda chamada: repetir a cobrança com a mesma chave nunca cobra duas vezes.
 * Falha passageira vira {@link PaymentGatewayUnavailableException}.
 */
public interface PaymentGateway {

    /**
     * Cobra o pedido.
     *
     * @param orderId o pedido, que volta no resultado assíncrono (webhook) para a saga saber de quem é
     */
    Charge charge(UUID orderId, String idempotencyKey, Money amount);

    void refund(String paymentId, String idempotencyKey, Money amount);

    /** O resultado da cobrança; {@code PENDING} se o meio de pagamento ainda vai decidir. */
    record Charge(String paymentId, Result result) {
    }

    enum Result {
        APPROVED,
        DECLINED,
        PENDING
    }
}
