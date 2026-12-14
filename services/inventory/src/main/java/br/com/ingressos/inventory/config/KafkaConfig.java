package br.com.ingressos.inventory.config;

import br.com.ingressos.inventory.adapter.messaging.MalformedEventException;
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

/**
 * Tratamento de falha no consumo (ADR 12): algumas tentativas com espera crescente e, depois, a DLQ.
 * A mensagem que falhou sai do caminho, e as seguintes continuam sendo lidas.
 */
@Configuration(proxyBeanMethods = false)
class KafkaConfig {

    /** Mensagens do catálogo que o Inventário não conseguiu processar, para análise e reenvio manual. */
    static final String CATALOG_EVENTS_DLQ = "inventory.catalog-events.dlq";

    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafka) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, exception) -> new TopicPartition(CATALOG_EVENTS_DLQ, -1));
        // 1 tentativa + 2 novas, esperando 0,5 s e depois 1 s.
        var backOff = new ExponentialBackOffWithMaxRetries(2);
        backOff.setInitialInterval(500);
        backOff.setMultiplier(2.0);
        var handler = new DefaultErrorHandler(recoverer, backOff);
        // Mensagem ilegível continua ilegível: não adianta tentar de novo.
        handler.addNotRetryableExceptions(MalformedEventException.class);
        return handler;
    }

    /**
     * O tópico que o Inventário consome, declarado também aqui, com as mesmas partições que o catálogo
     * declara. Se o Inventário subir antes do principal, o tópico já nasce certo; sem isso, ele nasceria
     * com uma partição só, e o consumidor não leria as que o catálogo criasse depois.
     */
    @Bean
    NewTopic catalogEvents() {
        return TopicBuilder.name("catalog.events").partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic catalogEventsDlq() {
        return TopicBuilder.name(CATALOG_EVENTS_DLQ).partitions(1).replicas(1).build();
    }
}
