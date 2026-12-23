package br.com.ingressos.queue.config;

import br.com.ingressos.outbox.OutboxPublisher;
import br.com.ingressos.outbox.OutboxWriter;
import java.time.Clock;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionOperations;

/** Outbox da Fila e o tópico que ela publica (ADR 12). */
@Configuration(proxyBeanMethods = false)
class MessagingConfig {

    static final String OUTBOX_TABLE = "outbox";

    @Bean
    OutboxWriter outboxWriter(JdbcClient jdbc, Clock clock) {
        return new OutboxWriter(jdbc, OUTBOX_TABLE, clock);
    }

    @Bean
    OutboxPublisher outboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka,
            TransactionOperations transactions, Clock clock) {
        return new OutboxPublisher(jdbc, kafka, transactions, OUTBOX_TABLE, clock);
    }

    /** Três partições: a ordem vale por sessão (a chave), e sessões diferentes são lidas em paralelo. */
    @Bean
    NewTopic queueEvents() {
        return TopicBuilder.name("queue.events").partitions(3).replicas(1).build();
    }
}
