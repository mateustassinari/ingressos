package br.com.ingressos.queue.adapter.events;

import br.com.ingressos.outbox.OutboxWriter;
import br.com.ingressos.queue.application.QueueEventPublisher;
import br.com.ingressos.queue.domain.QueuePositionAssigned;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Grava os eventos da Fila no outbox, na mesma transação da posição. O publicador os envia depois ao tópico
 * {@value #TOPIC}, com a sessão como chave.
 */
@Component
class OutboxQueueEventPublisher implements QueueEventPublisher {

    static final String TOPIC = "queue.events";

    private final OutboxWriter outbox;
    private final JsonMapper json;

    OutboxQueueEventPublisher(OutboxWriter outbox, JsonMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    /** O contrato, separado do domínio. Sem o id da conta: quem mede a fila não precisa saber quem é. */
    record QueuePositionAssignedV1(UUID eventDayId, UUID positionId, long number, Instant arrivedAt) {
    }

    @Override
    public void publish(QueuePositionAssigned event) {
        var message = new QueuePositionAssignedV1(event.eventDayId().value(), event.positionId().value(),
                event.number(), event.arrivedAt());
        outbox.append(TOPIC, event.eventDayId().value().toString(), "QueuePositionAssigned", 1,
                json.writeValueAsString(message));
    }
}
