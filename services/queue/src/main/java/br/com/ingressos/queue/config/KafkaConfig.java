package br.com.ingressos.queue.config;

import br.com.ingressos.queue.adapter.messaging.MalformedEventException;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Tratamento de falha no consumo (ADR 12): algumas tentativas com espera crescente e, depois, a DLQ.
 * A mensagem que falhou sai do caminho, e as seguintes continuam sendo lidas.
 */
@Configuration(proxyBeanMethods = false)
class KafkaConfig {

    /** Mensagens do catálogo que a Fila não conseguiu processar, para análise e reenvio manual. */
    static final String CATALOG_EVENTS_DLQ = "queue.catalog-events.dlq";
    static final String PAYMENT_EVENTS = "payment.events";
    /** Só mensagens ilegíveis do Pagamento. As outras são tentadas até dar certo. */
    static final String PAYMENT_EVENTS_DLQ = "queue.payment-events.dlq";

    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafka) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, exception) -> new TopicPartition(
                        PAYMENT_EVENTS.equals(record.topic()) ? PAYMENT_EVENTS_DLQ : CATALOG_EVENTS_DLQ, -1));
        // 1 tentativa + 2 novas, esperando 0,5 s e depois 1 s.
        var backOff = new ExponentialBackOffWithMaxRetries(2);
        backOff.setInitialInterval(500);
        backOff.setMultiplier(2.0);
        var handler = new DefaultErrorHandler(recoverer, backOff);
        // Perder o aviso de que o PSP voltou deixaria a fila parada para sempre: esse não desiste.
        handler.setBackOffFunction((record, exception) ->
                PAYMENT_EVENTS.equals(record.topic()) ? new FixedBackOff(1_000, FixedBackOff.UNLIMITED_ATTEMPTS) : null);
        // Mensagem ilegível continua ilegível: não adianta tentar de novo.
        handler.addNotRetryableExceptions(MalformedEventException.class);
        return handler;
    }

    /**
     * O tópico que a Fila consome, declarado também aqui, com as mesmas partições que o catálogo
     * declara. Se a Fila subir antes do principal, o tópico já nasce certo; sem isso, ele nasceria
     * com uma partição só, e o consumidor não leria as que o catálogo criasse depois.
     */
    @Bean
    NewTopic catalogEvents() {
        return TopicBuilder.name("catalog.events").partitions(3).replicas(1).build();
    }

    /** Uma partição, como o Pagamento declara: a ordem entre a queda e a volta importa. */
    @Bean
    NewTopic paymentEvents() {
        return TopicBuilder.name(PAYMENT_EVENTS).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic paymentEventsDlq() {
        return TopicBuilder.name(PAYMENT_EVENTS_DLQ).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic catalogEventsDlq() {
        return TopicBuilder.name(CATALOG_EVENTS_DLQ).partitions(1).replicas(1).build();
    }
}
