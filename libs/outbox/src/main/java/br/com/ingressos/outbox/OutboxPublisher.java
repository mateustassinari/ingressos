package br.com.ingressos.outbox;

import br.com.ingressos.telemetry.StoredTrace;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Lê o outbox e envia os eventos ao broker, na ordem em que foram gravados.
 *
 * <p><b>Pelo menos uma vez:</b> o evento é marcado como publicado só depois de o broker confirmar.
 * Se o serviço cair entre a confirmação e a marcação, o evento sai de novo na próxima rodada.
 * Por isso todo consumidor ignora repetições ({@link ProcessedEvents}).
 *
 * <p><b>Ordem:</b> se duas instâncias do serviço publicassem ao mesmo tempo, uma poderia enviar o
 * evento 101 de uma sessão antes de a outra enviar o 50 da mesma sessão. Um advisory lock do Postgres
 * deixa só uma publicar por vez; a outra pula a rodada. Se um envio falha, a rodada para ali, sem
 * pular para os eventos seguintes, que tentam de novo na próxima.
 */
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    /** Eventos por rodada; cada rodada é uma transação. */
    static final int BATCH_SIZE = 100;
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionOperations transactions;
    private final OutboxTable table;
    private final Clock clock;

    public OutboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka, TransactionOperations transactions,
            String table, Clock clock) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.transactions = transactions;
        this.table = new OutboxTable(table);
        this.clock = clock;
    }

    /**
     * Publica o que estiver pendente, uma rodada atrás da outra, até não sobrar nada ou um envio falhar.
     *
     * @return quantos eventos foram publicados
     */
    public int publishPending() {
        int total = 0;
        while (true) {
            Batch batch = transactions.execute(status -> publishBatch());
            if (batch == null || batch.sent() == 0) {
                return total;
            }
            total += batch.sent();
            if (batch.stoppedEarly() || batch.sent() < BATCH_SIZE) {
                return total;
            }
        }
    }

    private Batch publishBatch() {
        // Uma chave de lock por tabela: o principal e o Inventário não disputam o mesmo lock.
        boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtext(:table))")
                .param("table", table.name())
                .query(Boolean.class)
                .single();
        if (!locked) {
            return new Batch(0, false);
        }

        List<Row> pending = jdbc.sql("""
                SELECT position, id, topic, message_key, event_type, event_version, payload, trace_parent
                FROM %s
                WHERE published_at IS NULL
                ORDER BY position
                LIMIT :limit
                """.formatted(table))
                .param("limit", BATCH_SIZE)
                .query((rs, n) -> new Row(rs.getLong("position"), rs.getObject("id", UUID.class),
                        rs.getString("topic"), rs.getString("message_key"), rs.getString("event_type"),
                        rs.getInt("event_version"), rs.getString("payload"), rs.getString("trace_parent")))
                .list();

        List<Long> sent = new ArrayList<>();
        boolean stoppedEarly = false;
        for (Row row : pending) {
            try {
                send(row);
                sent.add(row.position());
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                log.warn("Falha ao publicar o evento {} ({}); tenta de novo na próxima rodada", row.id(),
                        row.eventType(), e);
                stoppedEarly = true;
                break;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                stoppedEarly = true;
                break;
            }
        }
        if (!sent.isEmpty()) {
            jdbc.sql("UPDATE %s SET published_at = :now WHERE position IN (:sent)".formatted(table))
                    .param("now", Timestamp.from(clock.instant()))
                    .param("sent", sent)
                    .update();
        }
        return new Batch(sent.size(), stoppedEarly);
    }

    /** Envia e espera o broker confirmar: só então o evento conta como publicado. */
    private void send(Row row) throws ExecutionException, TimeoutException, InterruptedException {
        var record = new ProducerRecord<String, String>(row.topic(), row.key(), row.payload());
        record.headers().add(OutboxHeaders.EVENT_ID, row.id().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_TYPE, row.eventType().getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_VERSION,
                String.valueOf(row.eventVersion()).getBytes(StandardCharsets.UTF_8));
        // O envio, e quem ler o evento, continuam o rastro de quem o gravou.
        var sent = StoredTrace.resume(row.trace(), () -> kafka.send(record));
        sent.get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
    }

    private record Row(long position, UUID id, String topic, String key, String eventType, int eventVersion,
            String payload, @Nullable String trace) {
    }

    private record Batch(int sent, boolean stoppedEarly) {
    }
}
