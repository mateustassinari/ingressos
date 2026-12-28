package br.com.ingressos.notification.adapter.messaging

import br.com.ingressos.notification.application.CheckoutEventHandler
import br.com.ingressos.notification.domain.CheckoutEvent
import br.com.ingressos.outbox.OutboxHeaders
import br.com.ingressos.telemetry.TraceTags
import java.util.UUID
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.json.JsonMapper

/**
 * Lê o tópico do Checkout. Pedido pago e estorno viram e-mail; os outros eventos são ignorados.
 *
 * Falhas: uma mensagem ilegível vai direto para a DLQ; um erro ao enfileirar (SQS fora, por exemplo)
 * é tentado de novo algumas vezes antes de ir para a DLQ ([br.com.ingressos.notification.config.KafkaConfig]).
 */
@Component
class CheckoutEventsListener(
    private val handler: CheckoutEventHandler,
    private val json: JsonMapper,
) {

    @KafkaListener(topics = [TOPIC], groupId = "notification")
    fun on(record: ConsumerRecord<String, String>) {
        val event = when (val type = header(record, OutboxHeaders.EVENT_TYPE)) {
            "OrderPaid" -> read(record, type, OrderPaidV1::class.java).toEvent(eventId(record))
            "RefundIssued" -> read(record, type, RefundIssuedV1::class.java).toEvent(eventId(record))
            else -> return
        }
        TraceTags.order(event.orderId)
        handler.handle(event)
    }

    private fun <T : Any> read(record: ConsumerRecord<String, String>, type: String, contract: Class<T>): T {
        val version = header(record, OutboxHeaders.EVENT_VERSION)
        if (version != "1") {
            throw MalformedEventException("Versão de $type não suportada: $version")
        }
        try {
            return json.readValue(record.value(), contract)
        } catch (e: JacksonException) {
            // JSON inválido, ou um campo obrigatório faltando.
            throw MalformedEventException("$type fora do contrato", e)
        }
    }

    private fun eventId(record: ConsumerRecord<String, String>): UUID {
        val value = header(record, OutboxHeaders.EVENT_ID)
        try {
            return UUID.fromString(value)
        } catch (e: IllegalArgumentException) {
            throw MalformedEventException("Cabeçalho event-id inválido: $value", e)
        }
    }

    private fun header(record: ConsumerRecord<String, String>, name: String): String {
        val header = record.headers().lastHeader(name)
            ?: throw MalformedEventException("Mensagem sem o cabeçalho $name")
        return String(header.value(), Charsets.UTF_8)
    }

    /** O JSON do pedido pago, versão 1. Só os campos que a Notificação usa; os outros são ignorados. */
    data class OrderPaidV1(val orderId: UUID, val buyerId: UUID, val amountCents: Long) {
        fun toEvent(eventId: UUID) = CheckoutEvent.OrderPaid(eventId, orderId, buyerId, amountCents)
    }

    /** O JSON do estorno, versão 1. */
    data class RefundIssuedV1(val orderId: UUID, val buyerId: UUID, val amountCents: Long) {
        fun toEvent(eventId: UUID) = CheckoutEvent.RefundIssued(eventId, orderId, buyerId, amountCents)
    }

    companion object {
        const val TOPIC = "checkout.events"
    }
}
