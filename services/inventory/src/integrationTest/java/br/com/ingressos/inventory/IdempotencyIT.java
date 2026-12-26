package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** A Idempotency-Key: repetir o pedido devolve a mesma reserva e nunca reserva duas vezes. */
@InventoryIntegrationTest
class IdempotencyIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    @Autowired
    private ReservationService reservations;

    @Autowired
    private JdbcClient jdbc;

    private HoldApi api;
    private final EventDayId eventDay = EventDayId.random();
    private final UUID buyer = UUID.randomUUID();

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.oneRow(eventDay, 10));
    }

    @Test
    void retryWithSameKeyReturnsTheSameHold() {
        MvcTestResult first = api.reserve(eventDay, buyer, "key-1", "[\"A1\", \"A2\"]");
        MvcTestResult retry = api.reserve(eventDay, buyer, "key-1", "[\"A1\", \"A2\"]");

        assertThat(retry).hasStatus(HttpStatus.CREATED);
        assertThat(retry).hasHeader("Idempotent-Replayed", "true");
        assertThat(HoldApi.holdId(retry)).isEqualTo(HoldApi.holdId(first));
        assertThat(read(retry, "$.obtained")).isEqualTo(List.of("A1", "A2"));
        assertThat(holdsOfBuyer()).isEqualTo(1);
    }

    /** Sem a chave, a repetição acharia os assentos ocupados pela primeira tentativa e diria 409. */
    @Test
    void retryOfAPartialHoldKeepsThePartialAnswer() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A4\"]");
        MvcTestResult first = api.reserve(eventDay, buyer, "key-2", "[\"A3\", \"A4\"]");
        MvcTestResult retry = api.reserve(eventDay, buyer, "key-2", "[\"A4\", \"A3\"]");

        assertThat(HoldApi.holdId(retry)).isEqualTo(HoldApi.holdId(first));
        assertThat(read(retry, "$.obtained")).isEqualTo(List.of("A3"));
        assertThat(read(retry, "$.partial")).isEqualTo(true);
    }

    @Test
    void sameKeyWithAnotherRequestIsRejected() {
        api.reserve(eventDay, buyer, "key-3", "[\"A5\"]");

        MvcTestResult other = api.reserve(eventDay, buyer, "key-3", "[\"A6\"]");

        assertThat(other).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(holdsOfBuyer()).isEqualTo(1);
    }

    @Test
    void keysOfDifferentBuyersAreIndependent() {
        MvcTestResult mine = api.reserve(eventDay, buyer, "same-key", "[\"A7\"]");
        MvcTestResult theirs = api.reserve(eventDay, UUID.randomUUID(), "same-key", "[\"A8\"]");

        assertThat(theirs).hasStatus(HttpStatus.CREATED);
        assertThat(theirs).doesNotContainHeader("Idempotent-Replayed");
        assertThat(HoldApi.holdId(theirs)).isNotEqualTo(HoldApi.holdId(mine));
    }

    /** Uma tentativa que não reservou nada não guarda a chave: tentar de novo tenta reservar de novo. */
    @Test
    void failedAttemptDoesNotKeepTheKey() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A9\"]");

        assertThat(api.reserve(eventDay, buyer, "key-4", "[\"A9\"]")).hasStatus(HttpStatus.CONFLICT);

        long keys = jdbc.sql("SELECT count(*) FROM idempotency_key WHERE buyer_id = :buyer")
                .param("buyer", buyer).query(Long.class).single();
        assertThat(keys).isZero();
    }

    /** O app manda o mesmo pedido várias vezes ao mesmo tempo: uma reserva só, e todos recebem ela. */
    @Test
    void simultaneousRetriesCreateOneHold() throws Exception {
        var request = new SeatRequest(eventDay, "Cadeira", List.of(new SeatLabel("A", 10)));
        var key = new IdempotencyKey("key-5");
        var start = new CountDownLatch(1);

        List<Future<ReservationService.Reservation>> attempts = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 20; i++) {
                attempts.add(executor.submit(() -> {
                    start.await();
                    return reservations.reserve(new Admission(new BuyerId(buyer), eventDay), key, request);
                }));
            }
            start.countDown();
        }

        var holdIds = new ArrayList<UUID>();
        for (Future<ReservationService.Reservation> attempt : attempts) {
            holdIds.add(attempt.get().hold().id().value());
        }
        assertThat(holdIds).containsOnly(holdIds.getFirst());
        assertThat(holdsOfBuyer()).isEqualTo(1);
    }

    private long holdsOfBuyer() {
        return jdbc.sql("SELECT count(*) FROM hold WHERE buyer_id = :buyer")
                .param("buyer", buyer).query(Long.class).single();
    }
}
