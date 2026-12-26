package br.com.ingressos.principal.config;

import br.com.ingressos.outbox.OutboxPublisher;
import br.com.ingressos.outbox.OutboxWriter;
import java.time.Clock;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionOperations;

/** Outbox do principal e os tópicos que ele publica (ADR 12). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class MessagingConfig {

    static final String OUTBOX_TABLE = "messaging.outbox";

    @Bean
    OutboxWriter outboxWriter(JdbcClient jdbc, Clock clock) {
        return new OutboxWriter(jdbc, OUTBOX_TABLE, clock);
    }

    @Bean
    OutboxPublisher outboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka,
            TransactionOperations transactions, Clock clock) {
        return new OutboxPublisher(jdbc, kafka, transactions, OUTBOX_TABLE, clock);
    }

    /** Três partições: a ordem vale por chave (sessão), e sessões diferentes são lidas em paralelo. */
    @Bean
    NewTopic catalogEvents() {
        return TopicBuilder.name("catalog.events").partitions(3).replicas(1).build();
    }

    /** Três partições, com a chave pelo pedido: os eventos de um pedido chegam em ordem. */
    @Bean
    NewTopic checkoutEvents() {
        return TopicBuilder.name("checkout.events").partitions(3).replicas(1).build();
    }

    /** Uma partição: são poucos eventos, e a ordem entre a queda e a volta do PSP importa. */
    @Bean
    NewTopic paymentEvents() {
        return TopicBuilder.name("payment.events").partitions(1).replicas(1).build();
    }
}
