package br.com.ingressos.notification.domain

import java.util.Locale

/** O e-mail pronto para sair. */
data class Email(val to: String, val subject: String, val body: String) {

    companion object {

        private val PT_BR: Locale = Locale.of("pt", "BR")

        /** Monta o texto de cada tipo de e-mail. */
        fun compose(task: EmailTask, to: String): Email {
            val order = task.orderId.toString().substring(0, 8)
            val amount = money(task.amountCents)
            return when (task.kind) {
                EmailKind.ORDER_CONFIRMED -> Email(
                    to,
                    "Pedido $order confirmado",
                    "Recebemos o pagamento de $amount. Seus ingressos estão garantidos.",
                )
                EmailKind.REFUND_ISSUED -> Email(
                    to,
                    "Estorno do pedido $order",
                    "O pagamento de $amount chegou depois que a reserva venceu e foi devolvido.",
                )
            }
        }

        /** Centavos em reais: 123456 vira "R$ 1.234,56". */
        fun money(cents: Long): String = String.format(PT_BR, "R$ %,d,%02d", cents / 100, cents % 100)
    }
}
