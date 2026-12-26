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
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chama as pessoas no ritmo combinado e trata quem não apareceu (ADR 6). */
@Service
public class CallingService {

    private static final int EXPIRED_BATCH = 200;

    private final CallingLine line;
    private final CallingPause pause;
    private final QueueEventPublisher events;
    private final CallingSettings settings;
    private final Clock clock;

    CallingService(CallingLine line, CallingPause pause, QueueEventPublisher events, CallingSettings settings, Clock clock) {
        this.line = line;
        this.pause = pause;
        this.events = events;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<EventDayId> roomsToCall() {
        return pause.current().paused() ? List.of() : line.withPeopleToCall(now());
    }

    /**
     * Chama as próximas pessoas de uma sala. Com mais de uma instância da Fila no ar, só uma chama por vez: o
     * ritmo é da sala, e não de cada instância. Com o PSP fora do ar, ninguém é chamado.
     *
     * @return quantas foram chamadas
     */
    @Transactional
    public int callNext(EventDayId eventDayId) {
        Instant now = now();
        CallingPause.State state = pause.hold();
        if (state.paused()) {
            return 0;
        }
        Optional<CallingLine.Spent> spent = line.lock(eventDayId);
        if (spent.isEmpty()) {
            return 0;
        }
        CallingPace.Turn turn = settings.ramp().paceAt(settings.pace(), state.resumedAt(), now)
                .next(afterPause(spent.get().until(), state.resumedAt()), now);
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
     * Quem não confirmou a tempo: na primeira vez, vai para trás; na segunda, perde o lugar. Durante a pausa, o
     * relógio de todos está parado.
     *
     * @return quantas chamadas vencidas foram tratadas
     */
    @Transactional
    public int expireCalls() {
        if (pause.hold().paused()) {
            return 0;
        }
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

    /** O tempo parado não conta como ritmo a gastar. */
    private static @Nullable Instant afterPause(@Nullable Instant spentUntil, @Nullable Instant resumedAt) {
        return spentUntil != null && resumedAt != null && spentUntil.isBefore(resumedAt) ? resumedAt : spentUntil;
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
