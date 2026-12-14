package br.com.ingressos.principal.checkout.domain;

import br.com.ingressos.shared.Money;

/** O pagamento chegou para uma reserva que não existia mais, e o dinheiro foi devolvido. */
public record RefundIssued(OrderId orderId, BuyerId buyer, String paymentId, Money amount)
        implements CheckoutDomainEvent {
}
