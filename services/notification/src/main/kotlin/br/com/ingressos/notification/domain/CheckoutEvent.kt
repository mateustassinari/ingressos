package br.com.ingressos.notification.domain

import java.util.UUID

/** Os eventos do Checkout que interessam à Notificação, já lidos do tópico. */
sealed interface CheckoutEvent {

    /** Id do evento no outbox: o mesmo em toda entrega repetida do mesmo evento. */
    val eventId: UUID
    val orderId: UUID
    val buyerId: UUID
    val amountCents: Long

    /** O pedido foi pago, e os assentos são do comprador. */
    data class OrderPaid(
        override val eventId: UUID,
        override val orderId: UUID,
        override val buyerId: UUID,
        override val amountCents: Long,
    ) : CheckoutEvent

    /** O pagamento chegou tarde, a reserva já tinha caído, e o dinheiro foi devolvido. */
    data class RefundIssued(
        override val eventId: UUID,
        override val orderId: UUID,
        override val buyerId: UUID,
        override val amountCents: Long,
    ) : CheckoutEvent
}
