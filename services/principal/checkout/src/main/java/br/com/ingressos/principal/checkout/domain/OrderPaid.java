package br.com.ingressos.principal.checkout.domain;

import br.com.ingressos.shared.Money;
import java.util.UUID;

/** Fim da saga com sucesso: pago, e os assentos da reserva foram vendidos. */
public record OrderPaid(OrderId orderId, BuyerId buyer, UUID holdId, Money amount, String paymentId)
        implements CheckoutDomainEvent {
}
