package br.com.ingressos.notification.domain

import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class EmailTaskTest {

    private val orderId = UUID.randomUUID()
    private val buyerId = UUID.randomUUID()

    @Test
    fun orderPaidBecomesOrderConfirmed() {
        val task = EmailTask.of(CheckoutEvent.OrderPaid(UUID.randomUUID(), orderId, buyerId, 60_000))

        assertThat(task.kind).isEqualTo(EmailKind.ORDER_CONFIRMED)
        assertThat(task.orderId).isEqualTo(orderId)
        assertThat(task.buyerId).isEqualTo(buyerId)
        assertThat(task.amountCents).isEqualTo(60_000)
    }

    @Test
    fun refundIssuedBecomesRefundEmail() {
        val task = EmailTask.of(CheckoutEvent.RefundIssued(UUID.randomUUID(), orderId, buyerId, 60_000))

        assertThat(task.kind).isEqualTo(EmailKind.REFUND_ISSUED)
    }

    /** É o que deixa reconhecer a repetição: o evento entregue de novo gera a mesma tarefa. */
    @Test
    fun sameEventAlwaysGivesTheSameTaskId() {
        val eventId = UUID.randomUUID()
        val first = EmailTask.of(CheckoutEvent.OrderPaid(eventId, orderId, buyerId, 60_000))
        val again = EmailTask.of(CheckoutEvent.OrderPaid(eventId, orderId, buyerId, 60_000))

        assertThat(again.id).isEqualTo(first.id)
    }

    @Test
    fun differentEventsGiveDifferentTaskIds() {
        val first = EmailTask.of(CheckoutEvent.OrderPaid(UUID.randomUUID(), orderId, buyerId, 60_000))
        val other = EmailTask.of(CheckoutEvent.OrderPaid(UUID.randomUUID(), orderId, buyerId, 60_000))

        assertThat(other.id).isNotEqualTo(first.id)
    }

    @Test
    fun sameEventWithAnotherKindGivesAnotherTaskId() {
        val eventId = UUID.randomUUID()

        assertThat(EmailTask.idFor(eventId, EmailKind.ORDER_CONFIRMED))
            .isNotEqualTo(EmailTask.idFor(eventId, EmailKind.REFUND_ISSUED))
    }
}
