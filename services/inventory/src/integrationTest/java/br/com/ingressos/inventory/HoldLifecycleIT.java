package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.HoldExpirationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** O fim da reserva: o comprador libera, ou o prazo vence. Nos dois casos, os assentos voltam. */
@InventoryIntegrationTest
class HoldLifecycleIT {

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
    private final UUID buyer = UUID.randomUUID();

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.oneRow(eventDay, 10));
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void releasedSeatsAreFreeForTheNextBuyerRightAway() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A1\", \"A2\"]"));

        assertThat(api.release(hold, buyer)).hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult next = api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"A2\"]");
        assertThat(read(next, "$.obtained")).isEqualTo(List.of("A1", "A2"));
        assertThat(status(hold)).isEqualTo("RELEASED");
    }

    @Test
    void releasingTwiceIsHarmless() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A3\"]"));

        assertThat(api.release(hold, buyer)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.release(hold, buyer)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void anotherBuyerCannotReleaseMyHold() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A4\"]"));

        assertThat(api.release(hold, UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.reserve(eventDay, UUID.randomUUID(), "[\"A4\"]")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void retryAfterReleaseShowsTheHoldAsReleased() {
        MvcTestResult first = api.reserve(eventDay, buyer, "key-r", "[\"A5\"]");
        api.release(HoldApi.holdId(first), buyer);

        MvcTestResult retry = api.reserve(eventDay, buyer, "key-r", "[\"A5\"]");

        assertThat(read(retry, "$.status")).isEqualTo("RELEASED");
    }

    @Test
    void expiredHoldReturnsItsSeats() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A6\", \"A7\"]"));

        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        assertThat(expiration.expireDue()).isPositive();

        assertThat(status(hold)).isEqualTo("EXPIRED");
        MvcTestResult next = api.reserve(eventDay, UUID.randomUUID(), "[\"A6\", \"A7\"]");
        assertThat(read(next, "$.obtained")).isEqualTo(List.of("A6", "A7"));
    }

    @Test
    void holdBeforeItsDeadlineStaysActive() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A8\"]"));

        clock.advance(Duration.ofMinutes(9));
        expiration.expireDue();

        assertThat(status(hold)).isEqualTo("ACTIVE");
        assertThat(api.reserve(eventDay, UUID.randomUUID(), "[\"A8\"]")).hasStatus(HttpStatus.CONFLICT);
    }

    /** Liberar uma reserva que já expirou não devolve os assentos de novo nem dá erro. */
    @Test
    void releasingAnExpiredHoldChangesNothing() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A9\"]"));
        clock.advance(Duration.ofMinutes(11));
        expiration.expireDue();
        api.reserve(eventDay, UUID.randomUUID(), "[\"A9\"]");

        assertThat(api.release(hold, buyer)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(status(hold)).isEqualTo("EXPIRED");
        assertThat(api.reserve(eventDay, UUID.randomUUID(), "[\"A9\"]")).hasStatus(HttpStatus.CONFLICT);
    }

    private String status(UUID hold) {
        return jdbc.sql("SELECT status FROM hold WHERE id = :id").param("id", hold).query(String.class).single();
    }
}
