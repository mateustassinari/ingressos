package br.com.ingressos.queue.domain;

import java.time.Instant;

/** O que a Fila conta aos outros serviços. */
public sealed interface QueueDomainEvent {

    EventDayId eventDayId();

    /** Uma pessoa entrou na sala e recebeu um lugar. */
    record QueuePositionAssigned(EventDayId eventDayId, PositionId positionId, long number, Instant arrivedAt)
            implements QueueDomainEvent {
    }

    /** Chegou a vez da pessoa. */
    record QueuePositionCalled(EventDayId eventDayId, PositionId positionId, AccountId accountId, Instant confirmBy,
            boolean lastChance) implements QueueDomainEvent {
    }

    /** Faltou à primeira chamada e foi para trás na fila. */
    record QueuePositionRequeued(EventDayId eventDayId, PositionId positionId, AccountId accountId)
            implements QueueDomainEvent {
    }

    /** Faltou à segunda chamada e perdeu o lugar. */
    record QueuePositionDropped(EventDayId eventDayId, PositionId positionId, AccountId accountId)
            implements QueueDomainEvent {
    }

    /** Confirmou presença e pode comprar. */
    record BuyerAdmitted(EventDayId eventDayId, PositionId positionId, AccountId accountId, Instant admittedAt)
            implements QueueDomainEvent {
    }
}
