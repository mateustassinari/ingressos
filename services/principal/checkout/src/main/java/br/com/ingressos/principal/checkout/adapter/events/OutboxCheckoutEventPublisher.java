package br.com.ingressos.principal.checkout.adapter.events;

import br.com.ingressos.outbox.OutboxWriter;
import br.com.ingressos.principal.checkout.adapter.events.CheckoutMessages.OrderPaidV1;
import br.com.ingressos.principal.checkout.adapter.events.CheckoutMessages.RefundIssuedV1;
import br.com.ingressos.principal.checkout.application.CheckoutEventPublisher;
import br.com.ingressos.principal.checkout.domain.CheckoutDomainEvent;
import br.com.ingressos.principal.checkout.domain.OrderPaid;
import br.com.ingressos.principal.checkout.domain.RefundIssued;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Grava os eventos do Checkout no outbox do principal, com o pedido como chave. */
@Component
class OutboxCheckoutEventPublisher implements CheckoutEventPublisher {

    static final String TOPIC = "checkout.events";
    private static final int VERSION = 1;

    private final OutboxWriter outbox;
    private final JsonMapper json;

    OutboxCheckoutEventPublisher(OutboxWriter outbox, JsonMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    @Override
    public void publish(CheckoutDomainEvent event) {
        Object message = switch (event) {
            case OrderPaid e -> OrderPaidV1.of(e);
            case RefundIssued e -> RefundIssuedV1.of(e);
        };
        outbox.append(TOPIC, event.orderId().value().toString(), event.getClass().getSimpleName(), VERSION,
                json.writeValueAsString(message));
    }
}
