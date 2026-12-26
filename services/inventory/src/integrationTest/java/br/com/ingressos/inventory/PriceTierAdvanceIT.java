package br.com.ingressos.inventory;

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
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * A virada exata do lote: quem pega a última vaga de um lote faz o próximo valer, a reserva que
 * atravessa a virada paga cada assento pelo lote dele, e o lote não volta quando a reserva vence.
 * Fixture: 5 vagas a R$ 150, 5 a R$ 200 e o resto a R$ 260.
 */
@InventoryIntegrationTest
class PriceTierAdvanceIT {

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

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.threeTiers(eventDay));
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void holdAcrossTheBoundaryPaysEachSeatByItsTier() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"A2\", \"A3\", \"A4\"]");

        MvcTestResult result = api.reserve(eventDay, UUID.randomUUID(), "[\"A5\", \"A6\"]");

        assertThat(read(result, "$.prices")).isEqualTo(List.of(
                Map.of("seat", "A5", "price", "150.00"), Map.of("seat", "A6", "price", "200.00")));
        assertThat(read(result, "$.total")).isEqualTo("350.00");
        assertThat(currentTier()).isEqualTo(1);
        assertThat(advanceEvents()).hasSize(1);
    }

    /** O assento devolvido volta ao setor, mas pelo preço de agora: o lote 1 não reabre. */
    @Test
    void expiredHoldDoesNotBringTheTierBack() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"A2\", \"A3\", \"A4\", \"A5\"]");
        assertThat(currentTier()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        expiration.expireDue();

        MvcTestResult again = api.reserve(eventDay, UUID.randomUUID(), "[\"A1\"]");
        assertThat(read(again, "$.prices[0].price")).isEqualTo("200.00");
        assertThat(currentTier()).isEqualTo(1);
    }

    /**
     * 300 compradores disputam os 20 assentos, um assento cada. Não importa a ordem em que as
     * transações terminam: exatamente 5 assentos saem a R$ 150, 5 a R$ 200, e cada lote vira uma vez só.
     */
    @Test
    void underContentionEachTierSellsExactlyItsQuantity() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> buyers = new ArrayList<>();
            for (int b = 0; b < 300; b++) {
                int seat = 1 + b % 20;
                buyers.add(executor.submit(() -> {
                    start.await();
                    try {
                        reservations.reserve(new Admission(BuyerId.random(), eventDay),
                                new IdempotencyKey(UUID.randomUUID().toString()),
                                new SeatRequest(eventDay, "Cadeira", List.of(new SeatLabel("A", seat))));
                    } catch (NoSeatAvailableException e) {
                        // O assento já era de outra pessoa: esperado na disputa.
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> buyer : buyers) {
                buyer.get();
            }
        }

        List<Long> prices = jdbc.sql("""
                SELECT hs.price_cents FROM hold_seat hs JOIN hold h ON h.id = hs.hold_id
                WHERE h.event_day_id = :eventDay ORDER BY hs.price_cents
                """).param("eventDay", eventDay.value()).query(Long.class).list();
        assertThat(prices).hasSize(20);
        assertThat(prices).filteredOn(p -> p == 15_000).hasSize(5);
        assertThat(prices).filteredOn(p -> p == 20_000).hasSize(5);
        assertThat(prices).filteredOn(p -> p == 26_000).hasSize(10);
        assertThat(currentTier()).isEqualTo(2);
        assertThat(advanceEvents()).hasSize(2);
    }

    private int currentTier() {
        return jdbc.sql("SELECT current_tier FROM section WHERE event_day_id = :eventDay AND name = 'Cadeira'")
                .param("eventDay", eventDay.value()).query(Integer.class).single();
    }

    private List<String> advanceEvents() {
        return jdbc.sql("""
                SELECT payload FROM outbox WHERE message_key = :key AND event_type = 'PriceTierAdvanced'
                ORDER BY position
                """).param("key", eventDay.value().toString()).query(String.class).list();
    }
}
