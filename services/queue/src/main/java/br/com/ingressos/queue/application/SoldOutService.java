package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.Availability;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Diz "esgotado" a quem não tem mais chance, em vez de deixar esperando. "Sem vaga agora" não é "sem vaga para sempre":
 * enquanto houver reserva sem pagar, os primeiros da fila continuam, porque ela pode voltar.
 */
@Service
public class SoldOutService {

    private static final Logger LOG = LoggerFactory.getLogger(SoldOutService.class);

    /** Pessoas por transação: uma fila de 50 mil não fica travada de uma vez. */
    static final int BATCH = 2_000;

    private final Availabilities availabilities;
    private final CallingLine line;
    private final QueuePositions positions;
    private final CallingSettings settings;
    private final TransactionOperations transactions;

    SoldOutService(Availabilities availabilities, CallingLine line, QueuePositions positions, CallingSettings settings,
            TransactionOperations transactions) {
        this.availabilities = availabilities;
        this.line = line;
        this.positions = positions;
        this.settings = settings;
        this.transactions = transactions;
    }

    /** Aviso do Inventário. */
    public void availabilityChanged(EventDayId eventDayId, long revision, Availability availability) {
        availabilities.save(eventDayId, revision, availability);
    }

    public List<EventDayId> roomsToRelease() {
        return availabilities.withoutTicketsAndPeopleWaiting();
    }

    /**
     * Libera quem está depois das posições que ainda têm chance.
     *
     * @return quantas pessoas receberam "esgotado"
     */
    public int release(EventDayId eventDayId) {
        int total = 0;
        while (true) {
            Integer released = transactions.execute(status -> releaseBatch(eventDayId));
            total += released == null ? 0 : released;
            if (released == null || released < BATCH) {
                break;
            }
        }
        if (total > 0) {
            LOG.info("Sessão {} sem vagas livres: {} pessoas da fila receberam esgotado", eventDayId.value(), total);
        }
        return total;
    }

    /** O número de vagas é lido a cada lote: se alguma voltou no meio, a liberação para. */
    private int releaseBatch(EventDayId eventDayId) {
        Optional<Availability> availability = availabilities.find(eventDayId);
        if (availability.isEmpty() || !availability.get().noneNow()) {
            return 0;
        }
        return line.dropSoldOutAfter(eventDayId, availability.get().peopleWithAChance(settings.peoplePerTicket()), BATCH);
    }

    /**
     * Quem chega agora entraria só para ser liberado em seguida: melhor dizer já. Quem tem um lugar continua com ele.
     *
     * @throws SoldOutException se não há mais chance para quem entra no fim da fila
     */
    void refuseIfNoChance(EventDayId eventDayId, AccountId accountId, Instant now) {
        Optional<Availability> availability = availabilities.find(eventDayId);
        if (availability.isEmpty() || !availability.get().noneNow()) {
            return;
        }
        boolean hasPlace = positions.findLatest(eventDayId, accountId)
                .filter(position -> position.asOf(now).status() != PositionStatus.DROPPED).isPresent();
        long withAChance = availability.get().peopleWithAChance(settings.peoplePerTicket());
        if (!hasPlace && line.countInLine(eventDayId, withAChance) >= withAChance) {
            throw new SoldOutException(availability.get().soldOut());
        }
    }
}
