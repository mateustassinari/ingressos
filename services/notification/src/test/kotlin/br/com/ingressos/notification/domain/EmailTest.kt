package br.com.ingressos.notification.domain

import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class EmailTest {

    private val orderId = UUID.fromString("5d2f8a10-3b4c-4d5e-8f60-718293a4b5c6")

    @Test
    fun formatsCentsAsReais() {
        assertThat(Email.money(123_456)).isEqualTo("R$ 1.234,56")
        assertThat(Email.money(60_000)).isEqualTo("R$ 600,00")
        assertThat(Email.money(5)).isEqualTo("R$ 0,05")
    }

    @Test
    fun orderConfirmedEmail() {
        val task = EmailTask(UUID.randomUUID(), EmailKind.ORDER_CONFIRMED, orderId, UUID.randomUUID(), 60_000)

        val email = Email.compose(task, "a@exemplo.invalid")

        assertThat(email.to).isEqualTo("a@exemplo.invalid")
        assertThat(email.subject).isEqualTo("Pedido 5d2f8a10 confirmado")
        assertThat(email.body).contains("R$ 600,00")
    }

    @Test
    fun refundEmail() {
        val task = EmailTask(UUID.randomUUID(), EmailKind.REFUND_ISSUED, orderId, UUID.randomUUID(), 60_000)

        val email = Email.compose(task, "a@exemplo.invalid")

        assertThat(email.subject).isEqualTo("Estorno do pedido 5d2f8a10")
        assertThat(email.body).contains("R$ 600,00")
    }
}
