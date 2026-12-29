package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.holdId;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.AvailabilityService;
import br.com.ingressos.inventory.application.HoldExpirationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** O aviso à Fila de quantas vagas restam. Fixture: 10 cadeiras e 1.000 vagas de pista. */
@InventoryIntegrationTest
class AvailabilityIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    @Autowired
    private AvailabilityService availability;

    @Autowired
    private HoldExpirationService expiration;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    private HoldApi api;
    private final EventDayId eventDay = EventDayId.random();
    private final UUID ana = UUID.randomUUID();

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.oneRow(eventDay, 10));
        availability.announceChanges();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    /** Livres e "podem voltar", somando cadeira e pista, em cada passo da reserva. */
    @Test
    void followsTheTicketsThroughTheSale() {
        UUID seats = holdId(api.reserve(eventDay, ana, "[\"A1\", \"A2\"]"));
        UUID standing = holdId(api.reserveStanding(eventDay, ana, 3));
        assertNext(1_005, 5);

        api.startConfirmation(seats, ana);
        api.confirm(seats);
        assertNext(1_005, 3);

        api.startConfirmation(standing, ana);
        assertNothingNew();
        api.paymentFailure(standing);
        assertNext(1_008, 0);

        api.reserveStanding(eventDay, ana, 1);
        assertNext(1_007, 1);
        clock.advance(Duration.ofMinutes(11));
        expiration.expireDue();
        assertNext(1_008, 0);
    }

    /** Muitas reservas entre dois avisos viram um aviso só, e o número dele cresce. */
    @Test
    void oneNoticePerRound() {
        for (int i = 0; i < 5; i++) {
            api.reserveStanding(eventDay, UUID.randomUUID(), 1);
        }
        assertNext(1_005, 5);
        api.reserveStanding(eventDay, UUID.randomUUID(), 1);
        assertNext(1_004, 6);

        List<Long> revisions = notices().stream().map(notice -> notice.get("revision").asLong()).toList();
        assertThat(revisions).isSorted().doesNotHaveDuplicates();
    }

    @Test
    void noticeFollowsTheContract() throws IOException {
        api.reserveStanding(eventDay, ana, 1);
        availability.announceChanges();

        JsonNode notice = notices().getLast();
        try (InputStream contract = getClass().getResourceAsStream("/contracts/availability-changed.v1.json")) {
            assertThat(notice.propertyNames()).containsExactlyElementsOf(json.readTree(contract).propertyNames());
        }
        assertThat(notice.get("eventDayId").asString()).isEqualTo(eventDay.value().toString());
    }

    private void assertNext(int available, int mayReturn) {
        int before = notices().size();
        availability.announceChanges();
        assertThat(notices()).hasSize(before + 1);
        assertThat(notices().getLast().get("available").asInt()).as("livres").isEqualTo(available);
        assertThat(notices().getLast().get("mayReturn").asInt()).as("podem voltar").isEqualTo(mayReturn);
    }

    private void assertNothingNew() {
        int before = notices().size();
        availability.announceChanges();
        assertThat(notices()).hasSize(before);
    }

    private List<JsonNode> notices() {
        return jdbc.sql("""
                SELECT payload FROM outbox WHERE message_key = :key AND event_type = 'AvailabilityChanged'
                ORDER BY position
                """).param("key", eventDay.value().toString()).query(String.class).list().stream()
                .map(json::readTree).toList();
    }
}
