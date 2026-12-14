package br.com.ingressos.notification.config

import br.com.ingressos.notification.adapter.messaging.CheckoutEventsListener
import br.com.ingressos.notification.adapter.messaging.MalformedEventException
import org.apache.kafka.clients.admin.NewTopic
import org.apache.kafka.common.TopicPartition
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.config.TopicBuilder
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.listener.CommonErrorHandler
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries

/**
 * Tratamento de falha no consumo (ADR 12): algumas tentativas com espera crescente e, depois, a DLQ.
 * A mensagem que falhou sai do caminho, e as seguintes continuam sendo lidas.
 */
@Configuration(proxyBeanMethods = false)
class KafkaConfig {

    @Bean
    fun kafkaErrorHandler(kafka: KafkaTemplate<String, String>): CommonErrorHandler {
        val recoverer = DeadLetterPublishingRecoverer(kafka) { _, _ -> TopicPartition(CHECKOUT_EVENTS_DLQ, -1) }
        // 1 tentativa + 2 novas, esperando 0,5 s e depois 1 s.
        val backOff = ExponentialBackOffWithMaxRetries(2).apply {
            initialInterval = 500
            multiplier = 2.0
        }
        return DefaultErrorHandler(recoverer, backOff).apply {
            // Mensagem ilegível continua ilegível: não adianta tentar de novo.
            addNotRetryableExceptions(MalformedEventException::class.java)
        }
    }

    /**
     * O tópico que a Notificação consome, declarado também aqui, com as mesmas partições que o principal
     * declara. Se a Notificação subir antes, o tópico já nasce certo.
     */
    @Bean
    fun checkoutEvents(): NewTopic = TopicBuilder.name(CheckoutEventsListener.TOPIC).partitions(3).replicas(1).build()

    @Bean
    fun checkoutEventsDlq(): NewTopic = TopicBuilder.name(CHECKOUT_EVENTS_DLQ).partitions(1).replicas(1).build()

    companion object {
        /** Mensagens do Checkout que a Notificação não conseguiu processar, para análise e reenvio manual. */
        const val CHECKOUT_EVENTS_DLQ = "notification.checkout-events.dlq"
    }
}
