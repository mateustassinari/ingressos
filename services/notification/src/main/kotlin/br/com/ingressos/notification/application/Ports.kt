package br.com.ingressos.notification.application

import br.com.ingressos.notification.domain.Email
import br.com.ingressos.notification.domain.EmailKind
import br.com.ingressos.notification.domain.EmailTask
import java.time.Instant
import java.util.UUID

/** A fila de trabalho dos e-mails (SQS). */
interface EmailQueue {
    fun enqueue(task: EmailTask)
}

/** Onde está o e-mail de cada comprador. A Identidade ainda não existe: por enquanto, um endereço falso. */
interface RecipientDirectory {
    fun emailOf(buyerId: UUID): String
}

/** O provedor que entrega o e-mail. Lança exceção se não conseguiu. */
interface EmailSender {
    fun send(notificationId: UUID, email: Email)
}

/** Registro dos e-mails já enviados, para não enviar o mesmo duas vezes. */
interface SentEmails {
    fun contains(notificationId: UUID): Boolean

    /** Grava o envio. Se o id já estiver gravado, não faz nada. */
    fun record(notificationId: UUID, kind: EmailKind, email: Email, sentAt: Instant)
}
