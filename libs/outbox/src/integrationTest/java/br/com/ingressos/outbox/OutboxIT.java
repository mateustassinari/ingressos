package br.com.ingressos.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.testing.PostgresTestConfiguration;
import br.com.ingressos.testing.RedpandaTestConfiguration;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.transaction.support.TransactionTemplate;

/** O outbox com Postgres e Redpanda de verdade: o que é gravado, o que sai, em que ordem e quantas vezes. */
@SpringBootTest(classes = OutboxTestApplication.class, properties = "spring.kafka.consumer.auto-offset-reset=earliest")
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class})
class OutboxIT {

    @Autowired
    private OutboxWriter writer;

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private ProcessedEvents processed;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ConsumerFactory<String, String> consumers;

    /** Um tópico por teste: nenhum teste lê a mensagem de outro. */
    private final String topic = "test." + UUID.randomUUID();

    @BeforeEach
    void publishLeftovers() {
        // Eventos de outros testes que ficaram pendentes não podem cair na contagem deste.
        publisher.publishPending();
    }

    @Test
    void committedEventIsPublishedOnceWithItsHeaders() {
        UUID id = transactions.execute(status -> writer.append(topic, "day-1", "EventDayPublished", 1, "{\"a\":1}"));

        assertThat(publisher.publishPending()).isEqualTo(1);
        assertThat(publisher.publishPending()).isZero();

        List<ConsumerRecord<String, String>> records = read(1);
        ConsumerRecord<String, String> record = records.getFirst();
        assertThat(record.key()).isEqualTo("day-1");
        assertThat(record.value()).isEqualTo("{\"a\":1}");
        assertThat(header(record, OutboxHeaders.EVENT_ID)).isEqualTo(String.valueOf(id));
        assertThat(header(record, OutboxHeaders.EVENT_TYPE)).isEqualTo("EventDayPublished");
        assertThat(header(record, OutboxHeaders.EVENT_VERSION)).isEqualTo("1");
    }

    @Test
    void rolledBackEventIsNeverPublished() {
        transactions.executeWithoutResult(status -> {
            writer.append(topic, "day-1", "EventDayPublished", 1, "{}");
            status.setRollbackOnly();
        });

        assertThat(publisher.publishPending()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE topic = :topic").param("topic", topic)
                .query(Long.class).single()).isZero();
    }

    @Test
    void eventsArriveInTheOrderTheyWereWritten() {
        for (int i = 1; i <= 5; i++) {
            int n = i;
            transactions.executeWithoutResult(status -> writer.append(topic, "day-1", "Step", 1, String.valueOf(n)));
        }

        publisher.publishPending();

        assertThat(read(5)).extracting(ConsumerRecord::value).containsExactly("1", "2", "3", "4", "5");
    }

    /** Com outra instância publicando (o lock ocupado), esta pula a rodada em vez de publicar junto. */
    @Test
    void onlyOnePublisherAtATime() throws Exception {
        transactions.executeWithoutResult(status -> writer.append(topic, "day-1", "Step", 1, "x"));
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> otherInstance = executor.submit(() -> transactions.executeWithoutResult(status -> {
                jdbc.sql("SELECT pg_advisory_xact_lock(hashtext('outbox'))").query(Object.class).single();
                locked.countDown();
                await(release);
            }));
            locked.await();

            assertThat(publisher.publishPending()).isZero();
            release.countDown();
            otherInstance.get();
        }

        assertThat(publisher.publishPending()).isEqualTo(1);
    }

    @Test
    void processedEventIsRecognizedTheSecondTime() {
        UUID eventId = UUID.randomUUID();

        assertThat(processed.markProcessed("stock", eventId)).isTrue();
        assertThat(processed.markProcessed("stock", eventId)).isFalse();
        assertThat(processed.markProcessed("another-consumer", eventId)).isTrue();
    }

    private List<ConsumerRecord<String, String>> read(int expected) {
        var records = new ArrayList<ConsumerRecord<String, String>>();
        try (Consumer<String, String> consumer = consumers.createConsumer("test-" + UUID.randomUUID(), null, null,
                propertiesEarliest())) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (records.size() < expected && System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(200)).forEach(records::add);
            }
        }
        assertThat(records).hasSize(expected);
        return records;
    }

    private static Properties propertiesEarliest() {
        var properties = new Properties();
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        return properties;
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
