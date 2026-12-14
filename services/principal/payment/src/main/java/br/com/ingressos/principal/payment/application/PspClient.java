package br.com.ingressos.principal.payment.application;

import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.util.UUID;

/**
 * Porta: a API do PSP. O adaptador traduz o modelo dele para o nosso; falha passageira (rede, timeout, 5xx)
 * vira {@link PspUnavailableException}.
 */
public interface PspClient {

    PspCharge charge(String idempotencyKey, UUID orderId, long amountCents);

    PspCharge find(String paymentId);

    void refund(String idempotencyKey, String paymentId, long amountCents);

    record PspCharge(String paymentId, PspPaymentStatus status) {
    }
}
