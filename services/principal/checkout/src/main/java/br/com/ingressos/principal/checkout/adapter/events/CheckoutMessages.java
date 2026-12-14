package br.com.ingressos.principal.checkout.adapter.events;

import br.com.ingressos.principal.checkout.domain.OrderPaid;
import br.com.ingressos.principal.checkout.domain.RefundIssued;
import java.util.UUID;

/** O JSON de cada evento do Checkout, versão 1. Contratos com outros serviços, separados do domínio. */
final class CheckoutMessages {

    private CheckoutMessages() {
    }

    record OrderPaidV1(UUID orderId, UUID buyerId, UUID holdId, long amountCents, String paymentId) {

        static OrderPaidV1 of(OrderPaid e) {
            return new OrderPaidV1(e.orderId().value(), e.buyer().value(), e.holdId(), e.amount().cents(),
                    e.paymentId());
        }
    }

    /** {@code buyerId} entrou depois da primeira versão: só acrescenta um campo, então continua na 1. */
    record RefundIssuedV1(UUID orderId, UUID buyerId, String paymentId, long amountCents) {

        static RefundIssuedV1 of(RefundIssued e) {
            return new RefundIssuedV1(e.orderId().value(), e.buyer().value(), e.paymentId(),
                    e.amount().cents());
        }
    }
}
