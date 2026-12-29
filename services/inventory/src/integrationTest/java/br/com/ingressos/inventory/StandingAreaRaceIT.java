package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.HoldExpirationService;
import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.NoSeatAvailableException;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.StandingRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 300 pessoas pedem de 1 a 4 vagas ao mesmo tempo numa pista de 100: a capacidade e o lote batem até a última vaga. */
@InventoryIntegrationTest
class StandingAreaRaceIT {

    private static final int BUYERS = 300;
    private static final int CAPACITY = 100;
    private static final int FIRST_TIER = 30;

    @Autowired
    private StockService stock;

    @Autowired
    private ReservationService reservations;

    @Autowired
    private HoldExpirationService expiration;

    @Autowired
    private JdbcClient jdbc;

    private final EventDayId eventDay = EventDayId.random();

    @RepeatedTest(5)
    void neverSellsBeyondTheCapacity() throws Exception {
        stock.register(StockFixtures.standing(eventDay, CAPACITY, FIRST_TIER));

        together(buyer -> reserve(BuyerId.random(), 1 + buyer % 4));

        assertThat(held("")).isEqualTo(CAPACITY);
        assertThat(available()).isZero();
        assertThat(held("AND price_cents = 10000")).as("vendidas no primeiro lote").isEqualTo(FIRST_TIER);
    }

    /** Metade desiste e parte das reservas vence enquanto outros reservam: nenhuma vaga some nem aparece a mais. */
    @RepeatedTest(5)
    void placesReturnedDuringTheRaceAreNeitherLostNorDoubled() throws Exception {
        stock.register(StockFixtures.standing(eventDay, CAPACITY, FIRST_TIER));

        together(buyer -> {
            var id = BuyerId.random();
            var hold = reserve(id, 1 + buyer % 4);
            if (hold == null) {
                return;
            }
            if (buyer % 2 == 0) {
                reservations.release(new Admission(id, eventDay), hold.hold().id());
            } else if (buyer % 5 == 0) {
                jdbc.sql("UPDATE hold SET expires_at = now() - INTERVAL '1 hour' WHERE id = :id")
                        .param("id", hold.hold().id().value()).update();
                expiration.expireDue();
            }
        });
        expiration.expireDue();

        assertThat(available() + held("")).isEqualTo(CAPACITY);
        assertThat(held("")).isPositive();
    }

    private ReservationService.@Nullable Reservation reserve(BuyerId buyer, int quantity) {
        try {
            return reservations.reserve(new Admission(buyer, eventDay), new IdempotencyKey(UUID.randomUUID().toString()),
                    new StandingRequest(eventDay, "Pista", quantity));
        } catch (NoSeatAvailableException soldOut) {
            return null;
        }
    }

    /** Vagas nas reservas que ainda valem. */
    private int held(String filter) {
        return jdbc.sql("""
                SELECT coalesce(sum(quantity), 0) FROM hold_standing JOIN hold ON hold.id = hold_id
                WHERE event_day_id = :eventDay AND status = 'ACTIVE'
                """ + filter).param("eventDay", eventDay.value()).query(Integer.class).single();
    }

    private int available() {
        return jdbc.sql("SELECT available FROM section WHERE event_day_id = :eventDay")
                .param("eventDay", eventDay.value()).query(Integer.class).single();
    }

    private interface Buyer {
        void run(int number) throws Exception;
    }

    private static void together(Buyer buyer) throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> all = new ArrayList<>();
            for (int i = 0; i < BUYERS; i++) {
                int number = i;
                all.add(executor.submit(() -> {
                    start.await();
                    buyer.run(number);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> one : all) {
                one.get();
            }
        }
    }
}
