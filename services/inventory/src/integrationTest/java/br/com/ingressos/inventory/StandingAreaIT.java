package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.holdId;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * A pista pela API: vagas por quantidade, sem lugar marcado. Fixture: 10 vagas, as 4 primeiras a R$ 100 e o resto a
 * R$ 150.
 */
@InventoryIntegrationTest
class StandingAreaIT {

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
    private final UUID ana = UUID.randomUUID();

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.standing(eventDay, 10, 4));
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void reservesByQuantity() {
        MvcTestResult hold = api.reserveStanding(eventDay, ana, 2);

        assertThat(hold).hasStatus(HttpStatus.CREATED);
        assertThat(read(hold, "$.requestedQuantity")).isEqualTo(2);
        assertThat(read(hold, "$.obtainedQuantity")).isEqualTo(2);
        assertThat(read(hold, "$.partial")).isEqualTo(false);
        assertThat(read(hold, "$.prices[*].price")).isEqualTo(List.of("100.00", "100.00"));
        assertThat(read(hold, "$.total")).isEqualTo("200.00");
        assertThat(available()).isEqualTo(8);
    }

    /** Restam 3 e a Ana pede 4: leva as 3 e decide se fica com elas, como no assento numerado. */
    @Test
    void takesWhatIsLeft() {
        api.reserveStanding(eventDay, UUID.randomUUID(), 6);
        api.reserveStanding(eventDay, UUID.randomUUID(), 1);

        MvcTestResult hold = api.reserveStanding(eventDay, ana, 4);

        assertThat(hold).hasStatus(HttpStatus.CREATED);
        assertThat(read(hold, "$.requestedQuantity")).isEqualTo(4);
        assertThat(read(hold, "$.obtainedQuantity")).isEqualTo(3);
        assertThat(read(hold, "$.partial")).isEqualTo(true);
        assertThat(api.reserveStanding(eventDay, UUID.randomUUID(), 1)).hasStatus(HttpStatus.CONFLICT);
    }

    /** Quem atravessa a virada paga cada vaga pelo lote dela, e a vaga devolvida não traz o preço antigo de volta. */
    @Test
    void tierAdvancesAndNeverComesBack() {
        MvcTestResult crossing = api.reserveStanding(eventDay, ana, 5);
        assertThat(read(crossing, "$.total")).isEqualTo("550.00");

        api.release(holdId(crossing), ana);
        assertThat(available()).isEqualTo(10);

        assertThat(read(api.reserveStanding(eventDay, UUID.randomUUID(), 1), "$.total")).isEqualTo("150.00");
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE message_key = :key AND event_type = 'PriceTierAdvanced'")
                .param("key", eventDay.value().toString()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void expiredAndUnpaidHoldsReturnTheirPlaces() {
        api.reserveStanding(eventDay, ana, 3);
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        expiration.expireDue();
        assertThat(available()).isEqualTo(10);

        UUID refused = holdId(api.reserveStanding(eventDay, ana, 2));
        api.startConfirmation(refused, ana);
        api.paymentFailure(refused);
        api.paymentFailure(refused);
        assertThat(available()).isEqualTo(10);
    }

    @Test
    void paidPlacesAreSoldForGood() {
        UUID hold = holdId(api.reserveStanding(eventDay, ana, 2));
        assertThat(read(api.startConfirmation(hold, ana), "$.total")).isEqualTo("200.00");
        assertThat(api.confirm(hold)).hasStatusOk();

        clock.advance(Duration.ofHours(3));
        expiration.expireDue();
        api.release(hold, ana);

        assertThat(available()).isEqualTo(8);
        assertThat(jdbc.sql("SELECT payload FROM outbox WHERE message_key = :key AND event_type = 'HoldConfirmed'")
                .param("key", eventDay.value().toString()).query(String.class).single())
                .contains("\"seats\":[]", "\"standing\":2", "\"totalCents\":20000");
    }

    /** O limite é da conta na sessão: 4 na cadeira e 2 na pista completam os 6. */
    @Test
    void limitAddsUpSeatsAndStanding() {
        EventDayId both = EventDayId.random();
        stock.register(StockFixtures.oneRow(both, 10));
        api.reserve(both, ana, "[\"A1\", \"A2\", \"A3\", \"A4\"]");

        MvcTestResult refused = api.reserveStanding(both, ana, 3);
        assertThat(refused).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(refused, "$.remaining")).isEqualTo(2);

        assertThat(api.reserveStanding(both, ana, 2)).hasStatus(HttpStatus.CREATED);
        assertThat(api.reserve(both, ana, "[\"A5\"]")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void repeatedRequestReturnsTheSameHold() {
        MvcTestResult first = api.reserveStanding(eventDay, ana, "key-1", 2);

        MvcTestResult repeated = api.reserveStanding(eventDay, ana, "key-1", 2);

        assertThat(repeated).hasHeader("Idempotent-Replayed", "true");
        assertThat(holdId(repeated)).isEqualTo(holdId(first));
        assertThat(read(repeated, "$.obtainedQuantity")).isEqualTo(2);
        assertThat(available()).isEqualTo(8);
        assertThat(api.reserveStanding(eventDay, ana, "key-1", 3)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"section\": \"Pista\"}",
            "{\"section\": \"Pista\", \"seats\": []}",
            "{\"section\": \"Pista\", \"seats\": [\"A1\"], \"quantity\": 2}"})
    void asksForSeatsOrForAQuantity(String body) {
        assertThat(api.post(eventDay, ana, "key-1", body)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"section\": \"Pista\", \"seats\": [\"A1\"]}",
            "{\"section\": \"Camarote\", \"quantity\": 2}",
            "{\"section\": \"Pista\", \"quantity\": 0}",
            "{\"section\": \"Pista\", \"quantity\": 7}"})
    void refusesWhatTheSectionDoesNotSell(String body) {
        assertThat(api.post(eventDay, ana, "key-1", body)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(available()).isEqualTo(10);
    }

    private Object available() {
        return read(mvc.get().uri("/event-days/" + eventDay.value() + "/seat-map").exchange(), "$.sections[0].available");
    }
}
