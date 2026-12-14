package br.com.ingressos.notification.adapter.sqs

import br.com.ingressos.notification.domain.EmailKind
import br.com.ingressos.notification.domain.EmailTask
import java.util.UUID

/** O JSON de uma tarefa na fila. Contrato da fila, separado do domínio. */
data class EmailTaskMessage(
    val id: UUID,
    val kind: EmailKind,
    val orderId: UUID,
    val buyerId: UUID,
    val amountCents: Long,
) {
    fun toTask() = EmailTask(id, kind, orderId, buyerId, amountCents)

    companion object {
        fun of(task: EmailTask) = EmailTaskMessage(task.id, task.kind, task.orderId, task.buyerId, task.amountCents)
    }
}
