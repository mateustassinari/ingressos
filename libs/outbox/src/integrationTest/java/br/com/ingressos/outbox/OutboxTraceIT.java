package br.com.ingressos.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.telemetry.StoredTrace;
import br.com.ingressos.testing.PostgresTestConfiguration;
import br.com.ingressos.testing.RedpandaTestConfiguration;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;

/** O evento sai do banco depois, por outra thread, e mesmo assim continua o rastro de quem o gravou (ADR 15). */
@SpringBootTest(classes = OutboxTestApplication.class, properties = "spring.kafka.template.observation-enabled=true")
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class})
class OutboxTraceIT {

    private static final String TRACE_ID = "0af7651916cd43dd8448eb211c80319c";
    private static final String STORED = "00-" + TRACE_ID + "-b7ad6b7169203331-01";

    @Autowired
    private OutboxWriter writer;

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ConsumerFactory<String, String> consumers;

    private final String topic = "test." + UUID.randomUUID();

    @Test
    void eventContinuesTheTraceOfWhoWroteIt() {
        UUID id = StoredTrace.resume(STORED, () -> writer.append(topic, "day-1", "EventDayPublished", 1, "{}"));
        assertThat(storedTrace(id)).isEqualTo(STORED);

        publisher.publishPending();

        assertThat(traceHeader(read())).startsWith("00-" + TRACE_ID + "-");
    }

    /** Os eventos gravados antes da coluna existir não têm rastro, e precisam sair do mesmo jeito. */
    @Test
    void eventWithoutATraceIsStillPublished() {
        UUID id = writer.append(topic, "day-1", "EventDayPublished", 1, "{}");
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE id = :id AND trace_parent IS NULL").param("id", id)
                .query(Long.class).single()).isEqualTo(1);

        publisher.publishPending();

        assertThat(traceHeader(read())).doesNotContain(TRACE_ID);
    }

    private String storedTrace(UUID id) {
        return jdbc.sql("SELECT trace_parent FROM outbox WHERE id = :id").param("id", id).query(String.class).single();
    }

    private static String traceHeader(ConsumerRecord<String, String> record) {
        return new String(record.headers().lastHeader(StoredTrace.HEADER).value(), StandardCharsets.UTF_8);
    }

    private ConsumerRecord<String, String> read() {
        var properties = new Properties();
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (Consumer<String, String> consumer = consumers.createConsumer("test-" + UUID.randomUUID(), null, null,
                properties)) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(200))) {
                    return record;
                }
            }
        }
        throw new AssertionError("O evento não chegou ao tópico");
    }
}
