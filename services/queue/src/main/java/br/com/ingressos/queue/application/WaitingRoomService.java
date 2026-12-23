package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PollingInterval;
import br.com.ingressos.queue.domain.PositionStatus;
import br.com.ingressos.queue.domain.QueuePosition;
import br.com.ingressos.queue.domain.WaitingRoom;
import br.com.ingressos.shared.NotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;

/** Entrar na sala de espera e acompanhar o próprio lugar (ADR 6). */
@Service
public class WaitingRoomService {

    private final WaitingRooms rooms;
    private final QueuePositions positions;
    private final Arrivals arrivals;
    private final HumanVerifier verifier;
    private final VerificationSettings settings;
    private final Clock clock;

    WaitingRoomService(WaitingRooms rooms, QueuePositions positions, Arrivals arrivals, HumanVerifier verifier,
            VerificationSettings settings, Clock clock) {
        this.rooms = rooms;
        this.positions = positions;
        this.arrivals = arrivals;
        this.verifier = verifier;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * O que a pessoa vê do próprio lugar.
     *
     * @param peopleAhead quantas pessoas com lugar válido chegaram antes
     * @param needsVerification se a página precisa pedir a verificação humana de novo
     * @param askAgainIn quando a página deve perguntar outra vez
     */
    public record Place(PositionStatus status, long peopleAhead, boolean needsVerification, Duration askAgainIn) {
    }

    /**
     * O lugar, depois do pedido de entrada.
     *
     * @param created false se a pessoa já tinha o lugar
     */
    public record Entry(Place place, boolean created) {
    }

    /** A sala e a hora do servidor, para a contagem regressiva não depender do relógio da pessoa. */
    public record Room(WaitingRoom room, boolean open, Instant serverTime) {
    }

    /**
     * Entra na fila ou volta para o próprio lugar.
     *
     * @throws WaitingRoomClosedException se a sala ainda não abriu
     */
    public Entry enter(EventDayId eventDayId, AccountId accountId, String verificationToken) {
        Instant now = now();
        WaitingRoom room = room(eventDayId);
        if (!room.isOpen(now)) {
            throw new WaitingRoomClosedException(room.opensAt());
        }
        Arrivals.Arrival arrival = arrivals.register(eventDayId, accountId, verificationToken, now);
        QueuePosition position = arrival.position();
        if (arrival.verificationStarted()) {
            // Depois da transação: o lugar já está garantido, seja qual for a demora do fornecedor.
            verifier.verifyLater(position.id(), now, verificationToken);
        }
        return new Entry(place(position, now), arrival.created());
    }

    public Place find(EventDayId eventDayId, AccountId accountId) {
        return positions.findLatest(eventDayId, accountId)
                .map(position -> place(position, now()))
                .orElseThrow(() -> new NotFoundException("Você não está nesta fila."));
    }

    public Room describe(EventDayId eventDayId) {
        Instant now = now();
        WaitingRoom room = room(eventDayId);
        return new Room(room, room.isOpen(now), now);
    }

    /** Tokens que o próprio fornecedor já recusaria não precisam mais ser lembrados. */
    public int forgetExpiredTokens() {
        return positions.deleteTokensExpiredBefore(now());
    }

    private Place place(QueuePosition position, Instant now) {
        long ahead = position.status() == PositionStatus.DROPPED ? 0 : positions.countAhead(position);
        return new Place(position.status(), ahead, position.needsVerification(now, settings.abandonedAfter()),
                PollingInterval.forPeopleAhead(ahead));
    }

    private WaitingRoom room(EventDayId eventDayId) {
        return rooms.find(eventDayId)
                .orElseThrow(() -> new NotFoundException("Esta sessão não tem sala de espera."));
    }

    /** Em microssegundos, a precisão do Postgres: o instante é comparado com o que o banco guardou. */
    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
