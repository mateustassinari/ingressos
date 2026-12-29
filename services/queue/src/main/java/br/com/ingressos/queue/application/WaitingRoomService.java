package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.Availability;
import br.com.ingressos.queue.domain.DropReason;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PollingInterval;
import br.com.ingressos.queue.domain.PositionStatus;
import br.com.ingressos.queue.domain.QueueDomainEvent.BuyerAdmitted;
import br.com.ingressos.queue.domain.QueuePosition;
import br.com.ingressos.queue.domain.WaitingRoom;
import br.com.ingressos.shared.NotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Entrar na sala de espera e acompanhar o próprio lugar (ADR 6). */
@Service
public class WaitingRoomService {

    private final WaitingRooms rooms;
    private final QueuePositions positions;
    private final Arrivals arrivals;
    private final HumanVerifier verifier;
    private final CallingLine line;
    private final CallingPause pause;
    private final QueueEventPublisher events;
    private final AdmissionTokens tokens;
    private final VerificationSettings settings;
    private final CallingSettings calling;
    private final SoldOutService soldOut;
    private final Availabilities availabilities;
    private final Clock clock;

    WaitingRoomService(WaitingRooms rooms, QueuePositions positions, Arrivals arrivals, HumanVerifier verifier,
            CallingLine line, CallingPause pause, QueueEventPublisher events, AdmissionTokens tokens,
            VerificationSettings settings, CallingSettings calling, SoldOutService soldOut,
            Availabilities availabilities, Clock clock) {
        this.soldOut = soldOut;
        this.availabilities = availabilities;
        this.rooms = rooms;
        this.positions = positions;
        this.arrivals = arrivals;
        this.verifier = verifier;
        this.line = line;
        this.pause = pause;
        this.events = events;
        this.tokens = tokens;
        this.settings = settings;
        this.calling = calling;
        this.clock = clock;
    }

    /**
     * O que a pessoa vê do próprio lugar.
     *
     * @param peopleAhead quantas pessoas ainda não chamadas estão na frente
     * @param paused se a fila está parada porque o pagamento está fora do ar; o lugar continua guardado
     * @param noTicketsNow se não há vaga livre agora: a fila espera alguma reserva não paga voltar
     * @param needsVerification se a página precisa pedir a verificação humana de novo
     * @param timeToConfirm quanto falta para confirmar presença; zero para quem não está sendo chamado. Na pausa,
     *         o relógio para, e a pessoa tem o prazo inteiro quando a fila voltar
     * @param lastChance se a pessoa já faltou a uma chamada
     * @param dropReason por que perdeu o lugar
     * @param admission com o que reservar; nulo para quem não está na vez
     * @param askAgainIn quando a página deve perguntar outra vez
     */
    public record Place(PositionStatus status, long peopleAhead, boolean paused, boolean noTicketsNow, boolean needsVerification,
            Duration timeToConfirm, boolean lastChance, @Nullable DropReason dropReason, @Nullable Admission admission,
            Duration askAgainIn) {
    }

    /**
     * O token da fila e quanto falta para ele vencer.
     *
     * @param token vai no pedido de reserva ao Inventário; quem o tem reserva no lugar da pessoa
     */
    public record Admission(String token, Duration timeToReserve) {

        @Override
        public String toString() {
            return "Admission[timeToReserve=" + timeToReserve + "]";
        }
    }

    /**
     * O lugar, depois do pedido de entrada.
     *
     * @param created false se a pessoa já tinha o lugar
     */
    public record Entry(Place place, boolean created) {
    }

    /**
     * A sala e a hora do servidor, para a contagem regressiva não depender do relógio da pessoa.
     *
     * @param soldOut se todos os ingressos já foram pagos
     */
    public record Room(WaitingRoom room, boolean open, boolean soldOut, Instant serverTime) {
    }

    /**
     * Entra na fila ou volta para o próprio lugar.
     *
     * @throws WaitingRoomClosedException se a sala ainda não abriu
     * @throws SoldOutException se não há mais chance para quem chega agora
     */
    public Entry enter(EventDayId eventDayId, AccountId accountId, String verificationToken) {
        Instant now = now();
        WaitingRoom room = room(eventDayId);
        if (!room.isOpen(now)) {
            throw new WaitingRoomClosedException(room.opensAt());
        }
        soldOut.refuseIfNoChance(eventDayId, accountId, now);
        Arrivals.Arrival arrival = arrivals.register(eventDayId, accountId, verificationToken, now);
        QueuePosition position = arrival.position();
        if (arrival.verificationStarted()) {
            // Depois da transação: o lugar já está garantido, seja qual for a demora do fornecedor.
            verifier.verifyLater(position.id(), now, verificationToken);
        }
        return new Entry(place(position, now), arrival.created());
    }

    public Place find(EventDayId eventDayId, AccountId accountId) {
        return place(latest(eventDayId, accountId), now());
    }

    /**
     * O "estou aqui" de quem foi chamado. Repetir não muda nada.
     *
     * @throws QueuePausedException se a fila está parada: o token gastaria o prazo sem a pessoa poder pagar
     * @throws NotYourTurnException se a pessoa não foi chamada ou o prazo passou
     */
    @Transactional
    public Place confirmPresence(EventDayId eventDayId, AccountId accountId) {
        // Antes de ler a posição: se a pausa acaba neste instante, o prazo lido já é o novo.
        boolean paused = pause.hold().paused();
        Instant now = now();
        QueuePosition position = latest(eventDayId, accountId).asOf(now);
        if (paused && position.status() == PositionStatus.CALLED) {
            throw new QueuePausedException();
        }
        // Em segundos inteiros, a precisão do token: o prazo do banco e o assinado são o mesmo.
        Instant until = now.plus(calling.admissionValidity()).truncatedTo(ChronoUnit.SECONDS);
        // Quem decide é a atualização: ela não vale se o prazo venceu ou a chamada já foi tratada.
        if (position.canConfirm(now) && line.admit(position.id(), now, until)) {
            events.publish(new BuyerAdmitted(eventDayId, position.id(), accountId, now));
        }
        // Lida de novo: num clique duplo, o outro pedido pode ter acabado de confirmar.
        QueuePosition confirmed = latest(eventDayId, accountId).asOf(now);
        if (confirmed.status() != PositionStatus.ADMITTED) {
            throw new NotYourTurnException();
        }
        return place(confirmed, now);
    }

    public Room describe(EventDayId eventDayId) {
        Instant now = now();
        WaitingRoom room = room(eventDayId);
        return new Room(room, room.isOpen(now),
                availabilities.find(eventDayId).filter(Availability::soldOut).isPresent(), now);
    }

    /** Tokens que o próprio fornecedor já recusaria não precisam mais ser lembrados. */
    public int forgetExpiredTokens() {
        return positions.deleteTokensExpiredBefore(now());
    }

    private Place place(QueuePosition stored, Instant now) {
        QueuePosition position = stored.asOf(now);
        long ahead = position.isInLine() ? positions.countAhead(position) : 0;
        boolean paused = pause.current().paused();
        return new Place(position.status(), ahead, paused, noTicketsNow(position.eventDayId()),
                position.needsVerification(now, settings.abandonedAfter()),
                timeToConfirm(position, paused, now), position.lastChance(), position.dropReason(), admission(position, now),
                PollingInterval.forPeopleAhead(ahead));
    }

    private boolean noTicketsNow(EventDayId eventDayId) {
        return availabilities.find(eventDayId).filter(Availability::noneNow).isPresent();
    }

    private Duration timeToConfirm(QueuePosition position, boolean paused, Instant now) {
        Instant confirmBy = position.confirmBy();
        if (confirmBy == null) {
            return Duration.ZERO;
        }
        if (paused) {
            return calling.presenceWindow();
        }
        return confirmBy.isBefore(now) ? Duration.ZERO : Duration.between(now, confirmBy);
    }

    private @Nullable Admission admission(QueuePosition position, Instant now) {
        Instant until = position.admittedUntil();
        if (position.status() != PositionStatus.ADMITTED || until == null) {
            return null;
        }
        return new Admission(tokens.issue(position.id(), position.eventDayId(), position.accountId(), now, until),
                Duration.between(now, until));
    }

    private QueuePosition latest(EventDayId eventDayId, AccountId accountId) {
        return positions.findLatest(eventDayId, accountId)
                .orElseThrow(() -> new NotFoundException("Você não está nesta fila."));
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
