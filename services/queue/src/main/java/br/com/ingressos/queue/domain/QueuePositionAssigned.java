package br.com.ingressos.queue.domain;

import java.time.Instant;

/** Uma pessoa entrou na sala e recebeu um lugar. */
public record QueuePositionAssigned(EventDayId eventDayId, PositionId positionId, long number, Instant arrivedAt) {
}
