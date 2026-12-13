package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.HoldExpirationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.time.Duration;
import java.time.Instant;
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

/** Os passos do pagamento que o Checkout chama: iniciar a confirmação, confirmar e liberar. */
@InventoryIntegrationTest
class HoldConfirmationIT {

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
    void startingConfirmationMovesTheHoldToTheLongDeadline() {
        UUID hold = reserve("[\"A1\", \"A2\"]");

        MvcTestResult started = api.startConfirmation(hold, buyer);

        assertThat(started).hasStatus(HttpStatus.OK);
        assertThat(read(started, "$.status")).isEqualTo("AWAITING_CONFIRMATION");
        assertThat(read(started, "$.total")).isEqualTo("600.00");
        assertThat(Instant.parse(read(started, "$.expiresAt").toString()))
                .isEqualTo(clock.instant().plus(Duration.ofHours(2)));
    }

    @Test
    void startingTwiceReturnsTheSameHold() {
        UUID hold = reserve("[\"A1\"]");
        MvcTestResult first = api.startConfirmation(hold, buyer);
        clock.advance(Duration.ofMinutes(1));

        MvcTestResult again = api.startConfirmation(hold, buyer);

        assertThat(again).hasStatus(HttpStatus.OK);
        assertThat(read(again, "$.expiresAt")).isEqualTo(read(first, "$.expiresAt"));
    }

    @Test
    void anotherBuyerCannotStartTheConfirmation() {
        UUID hold = reserve("[\"A1\"]");

        assertThat(api.startConfirmation(hold, UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** O prazo normal venceu e a expiração ainda não rodou: a reserva não pode ganhar o prazo longo. */
    @Test
    void startingAfterTheNormalDeadlineIsRejected() {
        UUID hold = reserve("[\"A1\"]");
        clock.advance(Duration.ofMinutes(11));

        MvcTestResult late = api.startConfirmation(hold, buyer);

        assertThat(late).hasStatus(HttpStatus.CONFLICT);
        assertThat(read(late, "$.holdStatus")).isEqualTo("ACTIVE");
    }

    @Test
    void awaitingHoldSurvivesTheNormalDeadline() {
        UUID hold = reserve("[\"A1\"]");
        api.startConfirmation(hold, buyer);

        clock.advance(Duration.ofMinutes(30));
        expiration.expireDue();

        assertThat(status(hold)).isEqualTo("AWAITING_CONFIRMATION");
    }

    @Test
    void awaitingHoldExpiresAtTheLongDeadline() {
        UUID hold = reserve("[\"A1\"]");
        api.startConfirmation(hold, buyer);

        clock.advance(Duration.ofHours(2).plusSeconds(1));
        expiration.expireDue();

        assertThat(status(hold)).isEqualTo("EXPIRED");
        assertThat(seatStatus("A", 1)).isEqualTo("FREE");
    }

    @Test
    void confirmationSellsTheSeats() {
        UUID hold = reserve("[\"A1\", \"A2\"]");
        api.startConfirmation(hold, buyer);

        MvcTestResult confirmed = api.confirm(hold);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(read(confirmed, "$.status")).isEqualTo("CONFIRMED");
        assertThat(List.of(seatStatus("A", 1), seatStatus("A", 2))).containsOnly("SOLD");
        assertThat(api.reserve(eventDay, UUID.randomUUID(), "[\"A1\"]")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void confirmedHoldNeverExpires() {
        UUID hold = reserve("[\"A1\"]");
        api.startConfirmation(hold, buyer);
        api.confirm(hold);

        clock.advance(Duration.ofHours(3));
        expiration.expireDue();

        assertThat(status(hold)).isEqualTo("CONFIRMED");
        assertThat(seatStatus("A", 1)).isEqualTo("SOLD");
    }

    @Test
    void confirmingTwiceIsHarmless() {
        UUID hold = reserve("[\"A1\"]");
        api.startConfirmation(hold, buyer);
        api.confirm(hold);

        MvcTestResult again = api.confirm(hold);

        assertThat(again).hasStatus(HttpStatus.OK);
        assertThat(read(again, "$.status")).isEqualTo("CONFIRMED");
    }

    /** O pagamento foi aprovado tarde demais: o Inventário recusa, e o Checkout estorna. */
    @Test
    void confirmingAfterTheLongDeadlineIsRejected() {
        UUID hold = reserve("[\"A1\"]");
        api.startConfirmation(hold, buyer);
        clock.advance(Duration.ofHours(2).plusSeconds(1));

        MvcTestResult late = api.confirm(hold);

        assertThat(late).hasStatus(HttpStatus.CONFLICT);
        assertThat(read(late, "$.holdStatus")).isEqualTo("AWAITING_CONFIRMATION");
        assertThat(seatStatus("A", 1)).isEqualTo("HELD");
    }

    @Test
    void confirmingWithoutStartingIsRejected() {
        UUID hold = reserve("[\"A1\"]");

        MvcTestResult result = api.confirm(hold);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(read(result, "$.holdStatus")).isEqualTo("ACTIVE");
    }

    @Test
    void paymentFailureReturnsTheSeats() {
        UUID hold = reserve("[\"A1\", \"A2\"]");
        api.startConfirmation(hold, buyer);

        MvcTestResult released = api.paymentFailure(hold);

        assertThat(read(released, "$.status")).isEqualTo("RELEASED");
        MvcTestResult next = api.reserve(eventDay, UUID.randomUUID(), "[\"A1\", \"A2\"]");
        assertThat(read(next, "$.obtained")).isEqualTo(List.of("A1", "A2"));
    }

    @Test
    void paymentFailureAfterConfirmationIsRejected() {
        UUID hold = reserve("[\"A1\"]");
        api.startConfirmation(hold, buyer);
        api.confirm(hold);

        MvcTestResult result = api.paymentFailure(hold);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(read(result, "$.holdStatus")).isEqualTo("CONFIRMED");
        assertThat(seatStatus("A", 1)).isEqualTo("SOLD");
    }

    @Test
    void buyerCannotReleaseWhilePaying() {
        UUID hold = reserve("[\"A1\"]");
        api.startConfirmation(hold, buyer);

        assertThat(api.release(hold, buyer)).hasStatus(HttpStatus.CONFLICT);
        assertThat(status(hold)).isEqualTo("AWAITING_CONFIRMATION");
    }

    private UUID reserve(String seats) {
        return HoldApi.holdId(api.reserve(eventDay, buyer, seats));
    }

    private String status(UUID hold) {
        return jdbc.sql("SELECT status FROM hold WHERE id = :id").param("id", hold).query(String.class).single();
    }

    private String seatStatus(String row, int number) {
        return jdbc.sql("""
                SELECT status FROM seat
                WHERE event_day_id = :day AND section = 'Cadeira' AND row_label = :row AND number = :number
                """).param("day", eventDay.value()).param("row", row).param("number", number)
                .query(String.class).single();
    }
}
