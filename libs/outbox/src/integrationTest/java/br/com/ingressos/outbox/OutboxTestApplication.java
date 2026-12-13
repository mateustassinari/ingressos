package br.com.ingressos.outbox;

import java.time.Clock;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionOperations;

/** Aplicação mínima para testar a biblioteca: Postgres, Redpanda e as três peças do outbox. */
@SpringBootApplication
class OutboxTestApplication {

    static final String TABLE = "outbox";

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    OutboxWriter outboxWriter(JdbcClient jdbc, Clock clock) {
        return new OutboxWriter(jdbc, TABLE, clock);
    }

    @Bean
    OutboxPublisher outboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka,
            TransactionOperations transactions, Clock clock) {
        return new OutboxPublisher(jdbc, kafka, transactions, TABLE, clock);
    }

    @Bean
    ProcessedEvents processedEvents(JdbcClient jdbc, Clock clock) {
        return new ProcessedEvents(jdbc, "processed_event", clock);
    }
}
