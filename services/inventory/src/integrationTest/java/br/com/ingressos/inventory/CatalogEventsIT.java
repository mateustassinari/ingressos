package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.ingressos.outbox.OutboxHeaders;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * O Inventário consumindo o tópico do catálogo pelo Redpanda: monta o estoque, ignora repetições e
 * tira do caminho a mensagem que não consegue ler.
 */
@InventoryIntegrationTest
class CatalogEventsIT {

    private static final String TOPIC = "catalog.events";
    private static final String DLQ = "inventory.catalog-events.dlq";
    private static final String CONTRACT_DAY_ID = "3f1c2b6e-0a4d-4c55-9a7e-1b2c3d4e5f60";

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private ConsumerFactory<String, String> consumers;

    @Autowired
    private JdbcClient jdbc;

    /** O exemplo do contrato, com outra sessão, para cada teste ter a sua. */
    private static String contractFor(UUID eventDayId) throws IOException {
        try (InputStream contract = CatalogEventsIT.class.getResourceAsStream("/contracts/event-day-published.v1.json")) {
            assertThat(contract).as("arquivo de contrato em libs/testing").isNotNull();
            return new String(contract.readAllBytes(), StandardCharsets.UTF_8)
                    .replace(CONTRACT_DAY_ID, eventDayId.toString());
        }
    }

    @Test
    void eventDayPublishedBuildsTheStock() throws Exception {
        UUID day = UUID.randomUUID();

        send(UUID.randomUUID(), "EventDayPublished", "1", contractFor(day));

        await().atMost(Duration.ofSeconds(20)).until(() -> seats(day) == 40);
        assertThat(sections(day)).containsExactly("Cadeira Superior", "Pista");
        assertThat(jdbc.sql("""
                SELECT price_cents FROM price_tier WHERE event_day_id = :day AND section = 'Cadeira Superior'
                ORDER BY position
                """).param("day", day).query(Long.class).list()).containsExactly(30_000L, 35_000L);
    }

    /**
     * A mesma mensagem entregue de novo é ignorada pelo id do evento. Para provar que é o id que
     * decide, a repetição traz outra sessão: se fosse processada, o estoque dela apareceria.
     */
    @Test
    void repeatedEventIsIgnored() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID repeated = UUID.randomUUID();
        UUID marker = UUID.randomUUID();

        send(eventId, "EventDayPublished", "1", contractFor(first));
        send(eventId, "EventDayPublished", "1", contractFor(repeated));
        // A partição é lida em ordem: quando o marcador chegar, a repetição já foi tratada.
        send(UUID.randomUUID(), "EventDayPublished", "1", contractFor(marker));

        await().atMost(Duration.ofSeconds(20)).until(() -> seats(marker) == 40);
        assertThat(seats(first)).isEqualTo(40);
        assertThat(seats(repeated)).isZero();
    }

    @Test
    void otherCatalogEventsAreIgnored() throws Exception {
        UUID marker = UUID.randomUUID();

        send(UUID.randomUUID(), "EventApproved", "1", "{\"eventId\": \"" + UUID.randomUUID() + "\"}");
        send(UUID.randomUUID(), "EventDayPublished", "1", contractFor(marker));

        await().atMost(Duration.ofSeconds(20)).until(() -> seats(marker) == 40);
    }

    /** A mensagem ilegível vai para a DLQ, e a seguinte é processada normalmente. */
    @Test
    void unreadableMessageGoesToTheDlqAndTheNextOneIsProcessed() throws Exception {
        UUID broken = UUID.randomUUID();
        UUID next = UUID.randomUUID();

        send(broken, "EventDayPublished", "1", "{ isto não é JSON");
        send(UUID.randomUUID(), "EventDayPublished", "1", contractFor(next));

        await().atMost(Duration.ofSeconds(20)).until(() -> seats(next) == 40);
        await().atMost(Duration.ofSeconds(10)).until(() -> dlqEventIds().contains(broken.toString()));
    }

    @Test
    void unknownVersionGoesToTheDlq() throws Exception {
        UUID future = UUID.randomUUID();

        send(future, "EventDayPublished", "2", contractFor(UUID.randomUUID()));

        await().atMost(Duration.ofSeconds(20)).until(() -> dlqEventIds().contains(future.toString()));
    }

    /** Todas as mensagens com a mesma chave: caem na mesma partição e são lidas em ordem. */
    private void send(UUID eventId, String type, String version, String payload) throws Exception {
        var record = new ProducerRecord<String, String>(TOPIC, "same-key", payload);
        record.headers().add(OutboxHeaders.EVENT_ID, eventId.toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_TYPE, type.getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_VERSION, version.getBytes(StandardCharsets.UTF_8));
        kafka.send(record).get();
    }

    private long seats(UUID eventDay) {
        return jdbc.sql("SELECT count(*) FROM seat WHERE event_day_id = :day").param("day", eventDay)
                .query(Long.class).single();
    }

    private List<String> sections(UUID eventDay) {
        return jdbc.sql("SELECT name FROM section WHERE event_day_id = :day ORDER BY name").param("day", eventDay)
                .query(String.class).list();
    }

    /**
     * Ids dos eventos que estão na DLQ até agora. Lê as partições direto, do começo ao fim, sem entrar
     * num grupo de consumidores (entrar num grupo leva segundos e não é o que o teste quer medir).
     */
    private List<String> dlqEventIds() {
        var ids = new ArrayList<String>();
        try (Consumer<String, String> consumer = consumers.createConsumer("dlq-reader", null)) {
            List<TopicPartition> partitions = consumer.partitionsFor(DLQ).stream()
                    .map(info -> new TopicPartition(DLQ, info.partition()))
                    .toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> end = consumer.endOffsets(partitions);
            while (partitions.stream().anyMatch(tp -> consumer.position(tp) < end.get(tp))) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    var header = record.headers().lastHeader(OutboxHeaders.EVENT_ID);
                    if (header != null) {
                        ids.add(new String(header.value(), StandardCharsets.UTF_8));
                    }
                }
            }
        }
        return ids;
    }
}
