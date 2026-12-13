package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.HoldExpired;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Devolve ao estoque os assentos das reservas vencidas. É a expiração que limpa as reservas
 * abandonadas, já que a reserva existe antes de qualquer pedido.
 */
@Service
public class HoldExpirationService {

    /** Reservas por transação: lotes pequenos seguram os assentos travados por pouco tempo. */
    static final int BATCH_SIZE = 100;

    private final SeatReservations reservations;
    private final InventoryEventPublisher events;
    private final TransactionOperations transactions;
    private final Clock clock;

    public HoldExpirationService(SeatReservations reservations, InventoryEventPublisher events,
            TransactionOperations transactions, Clock clock) {
        this.reservations = reservations;
        this.events = events;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * Expira tudo o que venceu até agora, um lote por transação.
     *
     * @return quantas reservas expiraram
     */
    public int expireDue() {
        int total = 0;
        int batch;
        do {
            List<SeatReservations.EndedHold> expired = transactions.execute(status -> {
                List<SeatReservations.EndedHold> ended = reservations.expireDue(clock.instant(), BATCH_SIZE);
                ended.forEach(hold -> events.publish(new HoldExpired(hold.holdId(), hold.eventDayId())));
                return ended;
            });
            batch = expired == null ? 0 : expired.size();
            total += batch;
        } while (batch == BATCH_SIZE);
        return total;
    }
}
