package br.com.ingressos.outbox;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Lado de quem consome: lembra quais eventos já foram processados, para ignorar as repetições que a
 * entrega "pelo menos uma vez" produz.
 *
 * <p>Precisa ser chamado <b>dentro da transação</b> que aplica o efeito do evento. Se o efeito for
 * desfeito, o registro também é, e a nova entrega processa o evento de novo.
 *
 * <p>Tabela esperada:
 *
 * <pre>
 * CREATE TABLE processed_event (
 *     consumer     varchar(100) NOT NULL,
 *     event_id     uuid         NOT NULL,
 *     processed_at timestamptz  NOT NULL,
 *     PRIMARY KEY (consumer, event_id)
 * );
 * </pre>
 */
public class ProcessedEvents {

    private final JdbcClient jdbc;
    private final OutboxTable table;
    private final Clock clock;

    public ProcessedEvents(JdbcClient jdbc, String table, Clock clock) {
        this.jdbc = jdbc;
        this.table = new OutboxTable(table);
        this.clock = clock;
    }

    /**
     * Registra o evento como processado por este consumidor.
     *
     * @return true se é a primeira vez (processe); false se é uma repetição (ignore)
     */
    public boolean markProcessed(String consumer, UUID eventId) {
        return jdbc.sql("""
                INSERT INTO %s (consumer, event_id, processed_at) VALUES (:consumer, :eventId, :now)
                ON CONFLICT (consumer, event_id) DO NOTHING
                """.formatted(table))
                .param("consumer", consumer)
                .param("eventId", eventId)
                .param("now", Timestamp.from(clock.instant()))
                .update() == 1;
    }

    /** Se o evento já foi processado por este consumidor, sem registrar nada. */
    public boolean isProcessed(String consumer, UUID eventId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM %s WHERE consumer = :consumer AND event_id = :eventId)"
                        .formatted(table))
                .param("consumer", consumer)
                .param("eventId", eventId)
                .query(Boolean.class)
                .single();
    }
}
