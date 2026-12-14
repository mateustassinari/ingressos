package br.com.ingressos.notification.domain

import java.util.UUID

/**
 * Um e-mail a enviar: é o que vai para a fila de trabalho.
 *
 * O [id] é calculado a partir do evento e do tipo de e-mail, nunca sorteado. Se o mesmo evento chegar
 * duas vezes (o Redpanda entrega pelo menos uma vez), sai a mesma tarefa, com o mesmo id, e quem envia
 * reconhece a repetição.
 */
data class EmailTask(
    val id: UUID,
    val kind: EmailKind,
    val orderId: UUID,
    val buyerId: UUID,
    val amountCents: Long,
) {

    companion object {

        /** A regra de qual evento vira qual e-mail. */
        fun of(event: CheckoutEvent): EmailTask {
            val kind = when (event) {
                is CheckoutEvent.OrderPaid -> EmailKind.ORDER_CONFIRMED
                is CheckoutEvent.RefundIssued -> EmailKind.REFUND_ISSUED
            }
            return EmailTask(idFor(event.eventId, kind), kind, event.orderId, event.buyerId, event.amountCents)
        }

        /** Mesmo evento e mesmo tipo dão sempre o mesmo id (UUID versão 3, a partir dos bytes). */
        fun idFor(eventId: UUID, kind: EmailKind): UUID =
            UUID.nameUUIDFromBytes("$eventId:$kind".toByteArray(Charsets.UTF_8))
    }
}
