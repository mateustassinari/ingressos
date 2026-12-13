package br.com.ingressos.principal.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.ingressos.principal.PrincipalIntegrationTest;
import br.com.ingressos.principal.catalog.application.CatalogEventPublisher;
import br.com.ingressos.principal.catalog.domain.EventDayId;
import br.com.ingressos.principal.catalog.domain.EventDayPublished;
import br.com.ingressos.principal.catalog.domain.EventId;
import br.com.ingressos.principal.catalog.domain.PriceTier;
import br.com.ingressos.principal.catalog.domain.SaleSchedule;
import br.com.ingressos.principal.catalog.domain.SeatMap;
import br.com.ingressos.principal.catalog.domain.SeatRow;
import br.com.ingressos.principal.catalog.domain.Section;
import br.com.ingressos.shared.Money;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Os eventos do catálogo saem pelo outbox, no formato combinado com quem consome. */
@PrincipalIntegrationTest
class CatalogEventsOutboxIT {

    private static final String CONTRACT = "/contracts/event-day-published.v1.json";

    @Autowired
    private CatalogEventPublisher publisher;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    /** A mesma sessão do arquivo de contrato vira exatamente aquele JSON. */
    @Test
    void eventDayPublishedMatchesTheContract() throws IOException {
        var eventDayId = UUID.fromString("3f1c2b6e-0a4d-4c55-9a7e-1b2c3d4e5f60");
        var event = new EventDayPublished(new EventDayId(eventDayId),
                new EventId(UUID.fromString("8a9b0c1d-2e3f-4a5b-8c7d-9e0f1a2b3c4d")),
                Instant.parse("2027-03-20T21:00:00Z"),
                new SaleSchedule(Instant.parse("2027-02-01T11:00:00Z"), Instant.parse("2027-02-01T12:00:00Z")),
                List.of(
                        Section.generalAdmission("Pista", 5_000, List.of(
                                new PriceTier("Lote 1", Money.of("150"), 1_000, null),
                                PriceTier.last("Lote 2", Money.of("200")))),
                        Section.reservedSeating("Cadeira Superior",
                                new SeatMap(List.of(new SeatRow("A", 20), new SeatRow("B", 20))), List.of(
                                        new PriceTier("Lote 1", Money.of("300"), null,
                                                Instant.parse("2027-02-10T23:59:59Z")),
                                        PriceTier.last("Lote 2", Money.of("350"))))));

        transactions.executeWithoutResult(status -> publisher.publish(event));

        OutboxRow row = lastRowWithKey(eventDayId.toString());
        assertThat(row.topic()).isEqualTo("catalog.events");
        assertThat(row.eventType()).isEqualTo("EventDayPublished");
        assertThat(row.eventVersion()).isEqualTo(1);
        try (InputStream contract = getClass().getResourceAsStream(CONTRACT)) {
            assertThat(contract).as("arquivo de contrato em libs/testing").isNotNull();
            assertThat(json.readTree(row.payload())).isEqualTo(json.readTree(contract));
        }
    }

    /** Se o caso de uso for desfeito, o evento também é: nada sai sem o dado. */
    @Test
    void rolledBackUseCaseLeavesNoEvent() {
        var eventDayId = UUID.randomUUID();
        var event = new EventDayPublished(new EventDayId(eventDayId), new EventId(UUID.randomUUID()),
                Instant.parse("2027-03-20T21:00:00Z"),
                new SaleSchedule(Instant.parse("2027-02-01T11:00:00Z"), Instant.parse("2027-02-01T12:00:00Z")),
                List.of(Section.generalAdmission("Pista", 100, List.of(PriceTier.last("Único", Money.of("50"))))));

        transactions.executeWithoutResult(status -> {
            publisher.publish(event);
            status.setRollbackOnly();
        });

        assertThat(jdbc.sql("SELECT count(*) FROM messaging.outbox WHERE message_key = :key")
                .param("key", eventDayId.toString()).query(Long.class).single()).isZero();
    }

    /** O publicador agendado envia o evento ao Redpanda e o marca como publicado em instantes. */
    @Test
    void eventLeavesTheOutboxShortly() {
        var eventDayId = UUID.randomUUID();
        var event = new EventDayPublished(new EventDayId(eventDayId), new EventId(UUID.randomUUID()),
                Instant.parse("2027-03-20T21:00:00Z"),
                new SaleSchedule(Instant.parse("2027-02-01T11:00:00Z"), Instant.parse("2027-02-01T12:00:00Z")),
                List.of(Section.generalAdmission("Pista", 100, List.of(PriceTier.last("Único", Money.of("50"))))));

        transactions.executeWithoutResult(status -> publisher.publish(event));

        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.sql("""
                SELECT published_at IS NOT NULL FROM messaging.outbox WHERE message_key = :key
                """).param("key", eventDayId.toString()).query(Boolean.class).single());
    }

    private OutboxRow lastRowWithKey(String key) {
        return jdbc.sql("""
                SELECT topic, event_type, event_version, payload FROM messaging.outbox
                WHERE message_key = :key ORDER BY position DESC LIMIT 1
                """)
                .param("key", key)
                .query((rs, n) -> new OutboxRow(rs.getString("topic"), rs.getString("event_type"),
                        rs.getInt("event_version"), rs.getString("payload")))
                .single();
    }

    private record OutboxRow(String topic, String eventType, int eventVersion, String payload) {
    }
}
