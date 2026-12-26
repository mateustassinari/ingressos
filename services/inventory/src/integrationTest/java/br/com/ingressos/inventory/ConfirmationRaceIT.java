package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.HoldConfirmationService;
import br.com.ingressos.inventory.application.HoldNotActiveException;
import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A corrida da saga: o webhook aprova o pagamento no mesmo instante em que o Checkout, por timeout,
 * manda liberar. Só um dos dois pode vencer, e os assentos precisam acompanhar quem venceu.
 */
@InventoryIntegrationTest
class ConfirmationRaceIT {

    private static final int ROUNDS = 30;

    @Autowired
    private StockService stock;

    @Autowired
    private ReservationService reservations;

    @Autowired
    private HoldConfirmationService confirmations;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void confirmAndReleaseNeverBothWin() throws Exception {
        int confirmed = 0;
        int released = 0;
        for (int round = 0; round < ROUNDS; round++) {
            HoldId hold = awaitingHold();
            var start = new CountDownLatch(1);
            Future<Boolean> confirm;
            Future<Boolean> release;
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                confirm = executor.submit(wins(start, () -> confirmations.confirm(hold)));
                release = executor.submit(wins(start, () -> confirmations.releaseForFailedPayment(hold)));
                start.countDown();
            }

            String status = status(hold);
            List<String> seats = seatStatuses(hold);
            assertThat(confirm.get() ^ release.get()).as("exatamente um vence na rodada %d", round).isTrue();
            if (confirm.get()) {
                confirmed++;
                assertThat(status).isEqualTo("CONFIRMED");
                assertThat(seats).containsOnly("SOLD");
            } else {
                released++;
                assertThat(status).isEqualTo("RELEASED");
                assertThat(seats).containsOnly("FREE");
            }
        }
        System.out.println("\nCorrida confirmar × liberar, " + ROUNDS + " rodadas: confirmar venceu " + confirmed
                + ", liberar venceu " + released);
    }

    /** Uma chamada vence se não foi recusada; a recusa (o outro venceu) é o resultado esperado de quem perde. */
    private static Callable<Boolean> wins(CountDownLatch start, Runnable call) {
        return () -> {
            start.await();
            try {
                call.run();
                return true;
            } catch (HoldNotActiveException lost) {
                return false;
            }
        };
    }

    private HoldId awaitingHold() {
        EventDayId eventDay = EventDayId.random();
        stock.register(StockFixtures.oneRow(eventDay, 4));
        UUID buyer = UUID.randomUUID();
        var request = new SeatRequest(eventDay, "Cadeira", List.of(new SeatLabel("A", 1), new SeatLabel("A", 2)));
        HoldId hold = reservations.reserve(new Admission(new BuyerId(buyer), eventDay),
                new IdempotencyKey(UUID.randomUUID().toString()), request).hold().id();
        confirmations.startConfirmation(hold, new BuyerId(buyer));
        return hold;
    }

    private String status(HoldId hold) {
        return jdbc.sql("SELECT status FROM hold WHERE id = :id").param("id", hold.value())
                .query(String.class).single();
    }

    private List<String> seatStatuses(HoldId hold) {
        return jdbc.sql("SELECT s.status FROM seat s JOIN hold_seat hs ON hs.seat_id = s.id WHERE hs.hold_id = :id")
                .param("id", hold.value()).query(String.class).list();
    }
}
