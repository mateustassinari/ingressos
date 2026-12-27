package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.holdId;
import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.HoldExpirationService;
import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.NoSeatAvailableException;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.PurchaseLimitExceededException;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Uma conta tem no máximo 6 ingressos por sessão, somando reservados e comprados. */
@InventoryIntegrationTest
class PurchaseLimitIT {

    private static final int LIMIT = 6;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    @Autowired
    private ReservationService reservations;

    @Autowired
    private HoldExpirationService expiration;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcClient jdbc;

    private HoldApi api;
    private final EventDayId eventDay = EventDayId.random();
    private final UUID ana = UUID.randomUUID();

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.oneRow(eventDay, 40));
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void ticketsOfSeveralHoldsAddUp() {
        reserved(ana, "[\"A1\", \"A2\", \"A3\", \"A4\"]");
        reserved(ana, "[\"A5\", \"A6\"]");

        MvcTestResult refused = api.reserve(eventDay, ana, "[\"A7\"]");

        assertThat(refused).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(refused, "$.remaining")).isEqualTo(0);
    }

    /** Nem uma parte do pedido é reservada: os três lugares continuam livres para o Davi. */
    @Test
    void requestBeyondTheLimitIsRefusedWhole() {
        reserved(ana, "[\"A1\", \"A2\", \"A3\", \"A4\"]");

        MvcTestResult refused = api.reserve(eventDay, ana, "[\"A5\", \"A6\", \"A7\"]");

        assertThat(refused).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(refused, "$.remaining")).isEqualTo(2);
        assertThat(read(refused, "$.detail").toString()).contains("ainda pode pegar 2");
        MvcTestResult davi = api.reserve(eventDay, UUID.randomUUID(), "[\"A5\", \"A6\", \"A7\"]");
        assertThat(read(davi, "$.obtained")).isEqualTo(List.of("A5", "A6", "A7"));
    }

    /** Só conta o que a pessoa levou: na reserva parcial, o assento que não veio não gasta o limite. */
    @Test
    void onlyObtainedSeatsCount() {
        reserved(UUID.randomUUID(), "[\"A1\"]");
        reserved(ana, "[\"A1\", \"A2\"]");

        reserved(ana, "[\"A3\", \"A4\", \"A5\", \"A6\", \"A7\"]");

        assertThat(api.reserve(eventDay, ana, "[\"A8\"]")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void ticketsBeingPaidAndPaidStillCount() {
        UUID hold = reserved(ana, "[\"A1\", \"A2\", \"A3\", \"A4\", \"A5\", \"A6\"]");

        api.startConfirmation(hold, ana);
        assertThat(api.reserve(eventDay, ana, "[\"A7\"]")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        api.confirm(hold);
        assertThat(api.reserve(eventDay, ana, "[\"A7\"]")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void releasedAndExpiredHoldsStopCounting() {
        String six = "[\"A1\", \"A2\", \"A3\", \"A4\", \"A5\", \"A6\"]";
        api.release(reserved(ana, six), ana);
        reserved(ana, six);

        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        expiration.expireDue();
        UUID refusedPayment = reserved(ana, six);

        api.startConfirmation(refusedPayment, ana);
        api.paymentFailure(refusedPayment);
        reserved(ana, six);
    }

    @Test
    void eachSessionAndEachAccountHasItsOwnLimit() {
        EventDayId sunday = EventDayId.random();
        stock.register(StockFixtures.oneRow(sunday, 10));
        String six = "[\"A1\", \"A2\", \"A3\", \"A4\", \"A5\", \"A6\"]";
        reserved(ana, six);

        assertThat(api.reserve(sunday, ana, six)).hasStatus(HttpStatus.CREATED);
        reserved(UUID.randomUUID(), "[\"A7\", \"A8\", \"A9\", \"A10\", \"A11\", \"A12\"]");
    }

    /** O app que não recebeu a resposta e repete o pedido recebe a mesma reserva, mesmo já no limite. */
    @Test
    void repeatedRequestStillReturnsTheHold() {
        String six = "[\"A1\", \"A2\", \"A3\", \"A4\", \"A5\", \"A6\"]";
        MvcTestResult first = api.reserve(eventDay, ana, "key-limit", six);

        MvcTestResult repeated = api.reserve(eventDay, ana, "key-limit", six);

        assertThat(repeated).hasStatus(HttpStatus.CREATED);
        assertThat(holdId(repeated)).isEqualTo(holdId(first));
    }

    /** O robô manda tudo junto, para nenhum pedido ver os outros: passam exatamente 6. */
    @Test
    void simultaneousRequestsDoNotGoBeyondTheLimit() throws Exception {
        for (int round = 0; round < 5; round++) {
            EventDayId sale = EventDayId.random();
            stock.register(StockFixtures.oneRow(sale, 40));
            var robot = BuyerId.random();

            int accepted = together(40, seat -> reserve(robot, sale, List.of(seat)));

            assertThat(accepted).isEqualTo(LIMIT);
            assertThat(seatsOf(robot, sale)).isEqualTo(LIMIT);
        }
    }

    /** Reservas de contas diferentes, com vários assentos disputados, continuam sem travar umas às outras. */
    @Test
    void manyAccountsCompetingStayWithinTheirLimits() throws Exception {
        EventDayId sale = EventDayId.random();
        stock.register(StockFixtures.oneRow(sale, 40));
        List<BuyerId> robots = List.of(BuyerId.random(), BuyerId.random(), BuyerId.random(), BuyerId.random());

        together(120, i -> reserve(robots.get(i % 4), sale, List.of(1 + i % 40, 1 + (i + 7) % 40)));

        assertThat(robots).allSatisfy(robot -> assertThat(seatsOf(robot, sale)).isBetween(1, LIMIT));
    }

    private UUID reserved(UUID buyer, String seats) {
        MvcTestResult result = api.reserve(eventDay, buyer, seats);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return holdId(result);
    }

    private boolean reserve(BuyerId buyer, EventDayId sale, List<Integer> seats) {
        try {
            reservations.reserve(new Admission(buyer, sale), new IdempotencyKey(UUID.randomUUID().toString()),
                    new SeatRequest(sale, "Cadeira", seats.stream().map(n -> new SeatLabel("A", n)).toList()));
            return true;
        } catch (PurchaseLimitExceededException | NoSeatAvailableException e) {
            return false;
        }
    }

    /** Faz {@code requests} pedidos ao mesmo tempo, numerados a partir de 1, e conta os aceitos. */
    private static int together(int requests, IntPredicate request) throws Exception {
        var gate = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 1; i <= requests; i++) {
                int number = i;
                results.add(executor.submit(() -> {
                    gate.await();
                    return request.test(number);
                }));
            }
            gate.countDown();
            int accepted = 0;
            for (Future<Boolean> result : results) {
                accepted += result.get() ? 1 : 0;
            }
            return accepted;
        }
    }

    private int seatsOf(BuyerId buyer, EventDayId sale) {
        return jdbc.sql("""
                SELECT count(*) FROM hold h JOIN hold_seat hs ON hs.hold_id = h.id
                WHERE h.buyer_id = :buyer AND h.event_day_id = :sale AND h.status = 'ACTIVE'
                """)
                .param("buyer", buyer.value()).param("sale", sale.value()).query(Integer.class).single();
    }
}
