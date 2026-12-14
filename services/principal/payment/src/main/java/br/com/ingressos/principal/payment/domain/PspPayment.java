package br.com.ingressos.principal.payment.domain;

import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.UUID;

/** Uma cobrança feita no PSP para um pedido. */
public record PspPayment(String paymentId, UUID orderId, Money amount, PspPaymentStatus status, Instant createdAt) {
}
