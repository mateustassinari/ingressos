package br.com.ingressos.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.ingressos.outbox.OutboxHeaders;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;

/** A sala nasce da sessão publicada pelo catálogo, lida do Redpanda. */
@QueueIntegrationTest
class CatalogEventsIT {

    private static final String CONTRACT_DAY_ID = "3f1c2b6e-0a4d-4c55-9a7e-1b2c3d4e5f60";

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private JdbcClient jdbc;

    /** A repetição traz outra sessão: se fosse processada, a sala dela apareceria. */
    @Test
    void publishedDayCreatesTheRoomOnceAndBadMessagesDoNotBlockTheNext() throws Exception {
        UUID event = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID repeated = UUID.randomUUID();
        UUID last = UUID.randomUUID();

        send(event, "EventDayPublished", contractFor(first));
        send(event, "EventDayPublished", contractFor(repeated));
        send(UUID.randomUUID(), "EventApproved", "{}");
        send(UUID.randomUUID(), "EventDayPublished", "{ isto não é JSON");
        send(UUID.randomUUID(), "EventDayPublished", "{\"eventDayId\": \"" + UUID.randomUUID() + "\"}");
        send(UUID.randomUUID(), "EventDayPublished", contractFor(last));

        await().atMost(Duration.ofSeconds(20)).until(() -> !opening(last).isEmpty());
        assertThat(opening(first)).containsExactly(Instant.parse("2027-02-01T11:00:00Z"));
        assertThat(opening(repeated)).isEmpty();
    }

    private List<Instant> opening(UUID day) {
        return jdbc.sql("SELECT opens_at FROM waiting_room WHERE event_day_id = :day").param("day", day)
                .query(Timestamp.class).list().stream().map(Timestamp::toInstant).toList();
    }

    private static String contractFor(UUID eventDayId) throws IOException {
        try (InputStream contract = CatalogEventsIT.class.getResourceAsStream("/contracts/event-day-published.v1.json")) {
            assertThat(contract).as("arquivo de contrato em libs/testing").isNotNull();
            return new String(contract.readAllBytes(), StandardCharsets.UTF_8)
                    .replace(CONTRACT_DAY_ID, eventDayId.toString());
        }
    }

    /** Mesma chave: caem na mesma partição e são lidas em ordem. */
    private void send(UUID eventId, String type, String payload) throws Exception {
        var record = new ProducerRecord<String, String>("catalog.events", "same-key", payload);
        record.headers().add(OutboxHeaders.EVENT_ID, eventId.toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_TYPE, type.getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_VERSION, "1".getBytes(StandardCharsets.UTF_8));
        kafka.send(record).get();
    }
}
