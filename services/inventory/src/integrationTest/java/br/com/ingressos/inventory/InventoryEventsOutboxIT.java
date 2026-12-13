package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Cada passo da reserva grava o seu evento no outbox, com a sessão como chave, e o evento sai. */
@InventoryIntegrationTest
class InventoryEventsOutboxIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    private HoldApi api;
    private final EventDayId eventDay = EventDayId.random();
    private final UUID buyer = UUID.randomUUID();

    @BeforeEach
    void registerStock() {
        api = new HoldApi(mvc);
        stock.register(StockFixtures.oneRow(eventDay, 10));
    }

    @Test
    void eachStepOfThePaymentLeavesItsEvent() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A1\", \"A2\"]"));
        api.startConfirmation(hold, buyer);
        api.confirm(hold);

        assertThat(eventTypes()).containsExactly("HoldCreated", "HoldAwaitingConfirmation", "HoldConfirmed");
        JsonNode confirmed = json.readTree(payload("HoldConfirmed"));
        assertThat(confirmed.get("holdId").asString()).isEqualTo(hold.toString());
        assertThat(confirmed.get("buyerId").asString()).isEqualTo(buyer.toString());
        assertThat(confirmed.get("totalCents").asLong()).isEqualTo(60_000L);
        assertThat(confirmed.get("seats").toString()).isEqualTo("[\"A1\",\"A2\"]");
    }

    @Test
    void releaseCarriesTheReason() {
        UUID hold = HoldApi.holdId(api.reserve(eventDay, buyer, "[\"A1\"]"));
        api.startConfirmation(hold, buyer);
        api.paymentFailure(hold);

        assertThat(json.readTree(payload("HoldReleased")).get("reason").asString()).isEqualTo("PAYMENT_FAILED");
    }

    @Test
    void eventsLeaveTheOutboxShortly() {
        api.reserve(eventDay, buyer, "[\"A1\"]");

        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.sql("""
                SELECT bool_and(published_at IS NOT NULL) FROM outbox WHERE message_key = :key
                """).param("key", eventDay.value().toString()).query(Boolean.class).single());
    }

    private List<String> eventTypes() {
        return jdbc.sql("SELECT event_type FROM outbox WHERE message_key = :key ORDER BY position")
                .param("key", eventDay.value().toString()).query(String.class).list();
    }

    private String payload(String type) {
        return jdbc.sql("SELECT payload FROM outbox WHERE message_key = :key AND event_type = :type")
                .param("key", eventDay.value().toString()).param("type", type).query(String.class).single();
    }
}
