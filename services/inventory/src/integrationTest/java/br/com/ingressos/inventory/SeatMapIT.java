package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.holdId;
import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.HoldExpirationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * O mapa de assentos: estado de cada assento, quantas reservas valendo cada um tem e o lote vigente.
 * Fixture: fileira A de 20, com 5 vagas a R$ 150, 5 a R$ 200 e o resto a R$ 260.
 */
@InventoryIntegrationTest
class SeatMapIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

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
    void freshStockHasEveryFreeSeatAndTheFirstTier() {
        MvcTestResult map = seatMap();

        assertThat(map).hasStatusOk();
        assertThat(read(map, "$.sections[0].seats.length()")).isEqualTo(20);
        assertThat(read(map, "$.sections[0].seats[0]")).isEqualTo(Map.of(
                "seat", "A1", "status", "FREE", "activeHolds", 0, "returned", false));
        assertThat(read(map, "$.sections[0].currentTier")).isEqualTo("Lote 1");
        assertThat(read(map, "$.sections[0].remainingInTier")).isEqualTo(5);
        assertThat(read(map, "$.sections[0].tiers[*].status")).isEqualTo(List.of("CURRENT", "UPCOMING", "UPCOMING"));
    }

    @Test
    void heldSeatsCountOneHoldEachAndTheTierAdvances() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"A2\", \"A3\", \"A4\", \"A5\", \"A6\"]");

        MvcTestResult map = seatMap();

        assertThat(read(map, "$.sections[0].seats[?(@.status == 'HELD')].seat"))
                .isEqualTo(List.of("A1", "A2", "A3", "A4", "A5", "A6"));
        assertThat(read(map, "$.sections[0].seats[?(@.status == 'HELD')].activeHolds"))
                .isEqualTo(List.of(1, 1, 1, 1, 1, 1));
        assertThat(read(map, "$.sections[0].currentTier")).isEqualTo("Lote 2");
        assertThat(read(map, "$.sections[0].remainingInTier")).isEqualTo(4);
        assertThat(read(map, "$.sections[0].tiers[*].status")).isEqualTo(List.of("CLOSED", "CURRENT", "UPCOMING"));
    }

    @Test
    void expiredHoldReturnsTheSeatsButNotTheTier() {
        api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"A2\", \"A3\", \"A4\", \"A5\", \"A6\"]");
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        expiration.expireDue();

        MvcTestResult map = seatMap();

        assertThat(read(map, "$.sections[0].seats[?(@.returned == true)].seat"))
                .isEqualTo(List.of("A1", "A2", "A3", "A4", "A5", "A6"));
        assertThat(read(map, "$.sections[0].seats[?(@.status != 'FREE')]")).isEqualTo(List.of());
        assertThat(read(map, "$.sections[0].currentTier")).isEqualTo("Lote 2");
        assertThat(read(map, "$.sections[0].tiers[0].status")).isEqualTo("CLOSED");
    }

    /**
     * O que a estratégia ingênua deixa no banco quando duas pessoas clicam juntas: o mesmo assento em duas
     * reservas ativas. Gravado direto aqui, porque a estratégia deste contexto é a correta.
     */
    @Test
    void seatInTwoActiveHoldsShowsTwoHolds() {
        UUID first = holdId(api.reserve(eventDay, UUID.randomUUID(), "[\"A7\"]"));
        UUID second = holdId(api.reserve(eventDay, UUID.randomUUID(), "[\"A8\"]"));
        jdbc.sql("""
                INSERT INTO hold_seat (hold_id, seat_id, price_cents)
                SELECT :second, hs.seat_id, hs.price_cents FROM hold_seat hs WHERE hs.hold_id = :first
                """)
                .param("first", first)
                .param("second", second)
                .update();

        MvcTestResult map = seatMap();

        assertThat(read(map, "$.sections[0].seats[?(@.seat == 'A7')].activeHolds")).isEqualTo(List.of(2));
        assertThat(read(map, "$.sections[0].seats[?(@.seat == 'A8')].activeHolds")).isEqualTo(List.of(1));
    }

    @Test
    void unknownEventDayIsNotFound() {
        MvcTestResult map = mvc.get().uri("/event-days/" + UUID.randomUUID() + "/seat-map").exchange();

        assertThat(map).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(map, "$.title")).isEqualTo("Sessão não encontrada");
    }

    private MvcTestResult seatMap() {
        return mvc.get().uri("/event-days/" + eventDay.value() + "/seat-map").exchange();
    }
}
