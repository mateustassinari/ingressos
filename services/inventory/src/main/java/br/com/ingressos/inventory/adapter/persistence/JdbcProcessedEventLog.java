package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.ProcessedEventLog;
import br.com.ingressos.outbox.ProcessedEvents;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** A tabela {@code processed_event}, pela biblioteca do outbox. */
@Repository
class JdbcProcessedEventLog implements ProcessedEventLog {

    private final ProcessedEvents processed;

    JdbcProcessedEventLog(JdbcClient jdbc, Clock clock) {
        this.processed = new ProcessedEvents(jdbc, "processed_event", clock);
    }

    @Override
    public boolean firstTime(String consumer, UUID eventId) {
        return processed.markProcessed(consumer, eventId);
    }
}
