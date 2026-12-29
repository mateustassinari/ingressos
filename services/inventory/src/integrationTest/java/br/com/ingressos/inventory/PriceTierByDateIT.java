package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.holdId;
import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.PublishedEventDay;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * O lote que acaba pela data. Fixture: uma pista de 500 e uma fileira de 10, com o lote 1 a R$ 100 até daqui a 5 minutos
 * e o lote 2 a R$ 150. O relógio só anda quando o teste manda.
 */
@InventoryIntegrationTest
class PriceTierByDateIT {

    private static final Duration UNTIL_THE_DATE = Duration.ofMinutes(5);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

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
        Instant date = clock.instant().plus(UNTIL_THE_DATE);
        var tiers = List.of(new PublishedEventDay.Tier("Lote 1", 10_000, 400, date),
                new PublishedEventDay.Tier("Lote 2", 15_000, null, null));
        stock.register(new PublishedEventDay(eventDay, List.of(
                new PublishedEventDay.Section("Cadeira", "RESERVED_SEATING", 10,
                        List.of(new PublishedEventDay.Row("A", 10)), tiers),
                new PublishedEventDay.Section("Pista", "GENERAL_ADMISSION", 500, List.of(), tiers))));
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void priceChangesExactlyAtTheDate() {
        clock.advance(UNTIL_THE_DATE.minusNanos(1_000));
        assertThat(total(api.reserveStanding(eventDay, ana, 1))).isEqualTo("100.00");
        assertThat(total(api.reserve(eventDay, ana, "[\"A1\"]"))).isEqualTo("100.00");

        clock.advance(Duration.ofNanos(1_000));
        assertThat(total(api.reserveStanding(eventDay, ana, 1))).isEqualTo("150.00");
        assertThat(total(api.reserve(eventDay, ana, "[\"A2\"]"))).isEqualTo("150.00");
    }

    /** Reservou antes da data e paga depois: o preço é o da reserva. */
    @Test
    void holdKeepsThePriceItWasMadeWith() {
        UUID hold = holdId(api.reserveStanding(eventDay, ana, 2));
        clock.advance(UNTIL_THE_DATE.plusMinutes(1));

        MvcTestResult paying = api.startConfirmation(hold, ana);

        assertThat(paying).hasStatus(HttpStatus.OK);
        assertThat(total(paying)).isEqualTo("200.00");
        assertThat(total(api.confirm(hold))).isEqualTo("200.00");
    }

    /** O mapa mostra o lote certo assim que a data chega, antes da primeira reserva. */
    @Test
    void mapShowsTheNewTierBeforeAnyoneReserves() {
        api.reserveStanding(eventDay, ana, 1);
        assertThat(standingSection("currentTier")).isEqualTo("Lote 1");
        assertThat(standingSection("remainingInTier")).isEqualTo(399);

        clock.advance(UNTIL_THE_DATE);

        assertThat(standingSection("currentTier")).isEqualTo("Lote 2");
        assertThat(standingSection("tiers[*].status")).isEqualTo(List.of("CLOSED", "CURRENT"));
        assertThat(standingSection("available")).as("as vagas do lote 1 continuam no setor").isEqualTo(499);
    }

    /** 200 pessoas reservam enquanto a data chega: quem veio depois da virada nunca paga o preço antigo. */
    @RepeatedTest(5)
    void nobodyPaysTheOldPriceAfterTheDate() throws Exception {
        clock.advance(UNTIL_THE_DATE.minusNanos(1_000));
        var start = new CountDownLatch(1);
        var aroundTheDate = new ArrayList<Future<String>>();
        var afterTheDate = new ArrayList<Future<String>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 100; i++) {
                aroundTheDate.add(executor.submit(() -> {
                    start.await();
                    return total(api.reserveStanding(eventDay, UUID.randomUUID(), 1));
                }));
            }
            start.countDown();
            Thread.sleep(20);
            clock.advance(Duration.ofNanos(1_000));
            for (int i = 0; i < 100; i++) {
                afterTheDate.add(executor.submit(() -> total(api.reserveStanding(eventDay, UUID.randomUUID(), 1))));
            }
        }

        for (Future<String> price : aroundTheDate) {
            assertThat(price.get()).isIn("100.00", "150.00");
        }
        for (Future<String> price : afterTheDate) {
            assertThat(price.get()).isEqualTo("150.00");
        }
        assertThat(sold(10_000) + sold(15_000)).isEqualTo(200);
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE message_key = :key AND event_type = 'PriceTierAdvanced'")
                .param("key", eventDay.value().toString()).query(Integer.class).single()).as("viradas").isEqualTo(1);
    }

    private int sold(int priceCents) {
        return jdbc.sql("""
                SELECT coalesce(sum(quantity), 0) FROM hold_standing JOIN hold ON hold.id = hold_id
                WHERE event_day_id = :eventDay AND price_cents = :price
                """).param("eventDay", eventDay.value()).param("price", priceCents).query(Integer.class).single();
    }

    private Object standingSection(String field) {
        return read(mvc.get().uri("/event-days/" + eventDay.value() + "/seat-map").exchange(), "$.sections[1]." + field);
    }

    private static String total(MvcTestResult hold) {
        return read(hold, "$.total").toString();
    }
}
