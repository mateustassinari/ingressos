package br.com.ingressos.outbox;

import br.com.ingressos.telemetry.StoredTrace;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Grava um evento no outbox. Precisa ser chamado <b>dentro da transação</b> que muda o dado:
 * se ela for desfeita, o evento some junto; se for confirmada, o evento fica para o publicador.
 * Assim, nenhum evento sai sem o dado, e nenhum dado fica sem o evento.
 *
 * <p>Tabela esperada (cada serviço cria a sua numa migração):
 *
 * <pre>
 * CREATE TABLE outbox (
 *     position      bigserial    PRIMARY KEY,  -- ordem de gravação: é a ordem de publicação
 *     id            uuid         NOT NULL UNIQUE,
 *     topic         varchar(100) NOT NULL,
 *     message_key   varchar(100) NOT NULL,
 *     event_type    varchar(100) NOT NULL,
 *     event_version integer      NOT NULL,
 *     payload       text         NOT NULL,
 *     created_at    timestamptz  NOT NULL,
 *     published_at  timestamptz,
 *     trace_parent  varchar(55)                -- rastro de quem gravou o evento
 * );
 * CREATE INDEX outbox_unpublished_idx ON outbox (position) WHERE published_at IS NULL;
 * </pre>
 */
public class OutboxWriter {

    private final JdbcClient jdbc;
    private final OutboxTable table;
    private final Clock clock;

    public OutboxWriter(JdbcClient jdbc, String table, Clock clock) {
        this.jdbc = jdbc;
        this.table = new OutboxTable(table);
        this.clock = clock;
    }

    /**
     * Grava o evento para ser publicado depois.
     *
     * @param key chave da mensagem: eventos com a mesma chave são lidos na ordem em que foram gravados
     * @param payload o evento em JSON
     * @return o id do evento, que vai no cabeçalho {@link OutboxHeaders#EVENT_ID}
     */
    public UUID append(String topic, String key, String eventType, int eventVersion, String payload) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO %s (id, topic, message_key, event_type, event_version, payload, created_at,
                    trace_parent)
                VALUES (:id, :topic, :key, :type, :version, :payload, :createdAt, :trace)
                """.formatted(table))
                .param("id", id)
                .param("topic", topic)
                .param("key", key)
                .param("type", eventType)
                .param("version", eventVersion)
                .param("payload", payload)
                .param("createdAt", Timestamp.from(clock.instant()))
                .param("trace", StoredTrace.current(), Types.VARCHAR)
                .update();
        return id;
    }
}
