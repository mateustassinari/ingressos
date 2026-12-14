package br.com.ingressos.principal.checkout.api;

import java.util.UUID;

/**
 * Porta de entrada do Checkout para o módulo de Pagamento: o resultado de uma cobrança que ficou
 * pendente, vindo do webhook do PSP ou de uma consulta. Repetir é inofensivo.
 */
public interface PaymentResults {

    void paymentApproved(UUID orderId);

    void paymentDeclined(UUID orderId);
}
