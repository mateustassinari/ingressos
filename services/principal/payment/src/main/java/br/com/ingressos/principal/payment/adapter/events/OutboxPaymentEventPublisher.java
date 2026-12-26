package br.com.ingressos.principal.payment.adapter.events;

import br.com.ingressos.outbox.OutboxWriter;
import br.com.ingressos.principal.payment.application.PaymentEventPublisher;
import br.com.ingressos.principal.payment.domain.PspHealthChanged;
import java.time.Instant;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Grava os eventos do Pagamento no outbox do principal. A chave é sempre a mesma: a queda chega antes da volta. */
@Component
class OutboxPaymentEventPublisher implements PaymentEventPublisher {

    static final String TOPIC = "payment.events";
    private static final String KEY = "psp";

    private final OutboxWriter outbox;
    private final JsonMapper json;

    OutboxPaymentEventPublisher(OutboxWriter outbox, JsonMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    /** Contrato com a Fila: {@code libs/testing}, {@code contracts/psp-health-changed.v1.json}. */
    record PspHealthChangedV1(boolean available, Instant changedAt) {
    }

    @Override
    public void publish(PspHealthChanged event) {
        outbox.append(TOPIC, KEY, "PspHealthChanged", 1,
                json.writeValueAsString(new PspHealthChangedV1(event.available(), event.changedAt())));
    }
}
