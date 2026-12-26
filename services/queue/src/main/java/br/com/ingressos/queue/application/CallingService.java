package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.CallingPace;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionCalled;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionDropped;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionRequeued;
import br.com.ingressos.queue.domain.QueuePosition;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chama as pessoas no ritmo combinado e trata quem não apareceu (ADR 6). */
@Service
public class CallingService {

    private static final int EXPIRED_BATCH = 200;

    private final CallingLine line;
    private final QueueEventPublisher events;
    private final CallingSettings settings;
    private final Clock clock;

    CallingService(CallingLine line, QueueEventPublisher events, CallingSettings settings, Clock clock) {
        this.line = line;
        this.events = events;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<EventDayId> roomsToCall() {
        return line.withPeopleToCall(now());
    }

    /**
     * Chama as próximas pessoas de uma sala. Com mais de uma instância da Fila no ar, só uma chama por vez: o
     * ritmo é da sala, e não de cada instância.
     *
     * @return quantas foram chamadas
     */
    @Transactional
    public int callNext(EventDayId eventDayId) {
        Instant now = now();
        Optional<CallingLine.Spent> spent = line.lock(eventDayId);
        if (spent.isEmpty()) {
            return 0;
        }
        CallingPace.Turn turn = settings.pace().next(spent.get().until(), now);
        if (turn.people() == 0) {
            return 0;
        }
        line.spend(eventDayId, turn.spentUntil());
        Instant confirmBy = now.plus(settings.presenceWindow());
        List<QueuePosition> called = line.callNext(eventDayId, turn.people(), confirmBy);
        for (QueuePosition position : called) {
            events.publish(new QueuePositionCalled(eventDayId, position.id(), position.accountId(), confirmBy,
                    position.lastChance()));
        }
        return called.size();
    }

    /**
     * Quem não confirmou a tempo: na primeira vez, vai para trás; na segunda, perde o lugar.
     *
     * @return quantas chamadas vencidas foram tratadas
     */
    @Transactional
    public int expireCalls() {
        List<QueuePosition> expired = line.lockExpiredCalls(now(), EXPIRED_BATCH);
        for (QueuePosition position : expired) {
            if (position.lastChance()) {
                line.drop(position.id());
                events.publish(new QueuePositionDropped(position.eventDayId(), position.id(), position.accountId()));
            } else {
                line.requeue(position.id(), line.placeAfter(position.eventDayId(), settings.secondChanceAfter()));
                events.publish(new QueuePositionRequeued(position.eventDayId(), position.id(), position.accountId()));
            }
        }
        return expired.size();
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
