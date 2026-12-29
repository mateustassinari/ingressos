package br.com.ingressos.queue.adapter.events;

import br.com.ingressos.outbox.OutboxWriter;
import br.com.ingressos.queue.application.QueueEventPublisher;
import br.com.ingressos.queue.domain.DropReason;
import br.com.ingressos.queue.domain.QueueDomainEvent;
import br.com.ingressos.queue.domain.QueueDomainEvent.BuyerAdmitted;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionAssigned;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionCalled;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionDropped;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionRequeued;
import br.com.ingressos.telemetry.CommittedMetrics;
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
    private final CommittedMetrics.Count entries;
    private final CommittedMetrics.Count calls;
    private final CommittedMetrics.Count missedCalls;
    private final CommittedMetrics.Count admissions;
    private final CommittedMetrics.Count absences;

    OutboxQueueEventPublisher(OutboxWriter outbox, JsonMapper json, CommittedMetrics metrics) {
        this.outbox = outbox;
        this.json = json;
        this.entries = metrics.count("ingressos.queue.entries");
        this.calls = metrics.count("ingressos.queue.calls");
        this.missedCalls = metrics.count("ingressos.queue.requeues");
        this.admissions = metrics.count("ingressos.queue.admissions");
        this.absences = metrics.count("ingressos.queue.drops", "reason", DropReason.ABSENT.name());
    }

    // Os contratos, separados do domínio. O de chegada vai sem o id da conta: quem mede a fila não precisa saber
    // quem é. Os outros levam, porque a Notificação avisa a pessoa.

    record QueuePositionAssignedV1(UUID eventDayId, UUID positionId, long number, Instant arrivedAt) {
    }

    record QueuePositionCalledV1(UUID eventDayId, UUID positionId, UUID accountId, Instant confirmBy,
            boolean lastChance) {
    }

    record QueuePositionRequeuedV1(UUID eventDayId, UUID positionId, UUID accountId) {
    }

    record QueuePositionDroppedV1(UUID eventDayId, UUID positionId, UUID accountId) {
    }

    record BuyerAdmittedV1(UUID eventDayId, UUID positionId, UUID accountId, Instant admittedAt) {
    }

    @Override
    public void publish(QueueDomainEvent event) {
        UUID day = event.eventDayId().value();
        Object message = switch (event) {
            case QueuePositionAssigned e ->
                    new QueuePositionAssignedV1(day, e.positionId().value(), e.number(), e.arrivedAt());
            case QueuePositionCalled e -> new QueuePositionCalledV1(day, e.positionId().value(),
                    e.accountId().value(), e.confirmBy(), e.lastChance());
            case QueuePositionRequeued e ->
                    new QueuePositionRequeuedV1(day, e.positionId().value(), e.accountId().value());
            case QueuePositionDropped e ->
                    new QueuePositionDroppedV1(day, e.positionId().value(), e.accountId().value());
            case BuyerAdmitted e ->
                    new BuyerAdmittedV1(day, e.positionId().value(), e.accountId().value(), e.admittedAt());
        };
        outbox.append(TOPIC, day.toString(), event.getClass().getSimpleName(), 1, json.writeValueAsString(message));
        counterOf(event).add();
    }

    private CommittedMetrics.Count counterOf(QueueDomainEvent event) {
        return switch (event) {
            case QueuePositionAssigned e -> entries;
            case QueuePositionCalled e -> calls;
            case QueuePositionRequeued e -> missedCalls;
            case QueuePositionDropped e -> absences;
            case BuyerAdmitted e -> admissions;
        };
    }
}
