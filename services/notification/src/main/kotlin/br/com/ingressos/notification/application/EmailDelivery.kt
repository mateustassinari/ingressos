package br.com.ingressos.notification.application

import br.com.ingressos.notification.domain.Email
import br.com.ingressos.notification.domain.EmailTask
import java.time.Clock
import java.time.Instant
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Envia o e-mail de uma tarefa da fila, uma vez só por tarefa.
 *
 * A mesma tarefa pode chegar mais de uma vez: o evento repetido gera a mesma tarefa, e a fila entrega
 * de novo a mensagem que não foi apagada a tempo. O registro dos enviados resolve as duas.
 *
 * Limite aceito: se o serviço cair depois de o provedor aceitar o e-mail e antes de gravar o registro,
 * a tarefa volta, e o e-mail sai de novo. Gravar antes de enviar trocaria isso por perder o e-mail, que
 * é pior. Só um provedor que aceite chave de idempotência fecha essa janela.
 */
@Service
class EmailDelivery(
    private val recipients: RecipientDirectory,
    private val sender: EmailSender,
    private val sent: SentEmails,
    private val clock: Clock,
) {

    /** Devolve false se a tarefa já tinha sido enviada antes. */
    fun deliver(task: EmailTask): Boolean {
        if (sent.contains(task.id)) {
            log.info("E-mail {} já enviado; repetição ignorada", task.id)
            return false
        }
        val email = Email.compose(task, recipients.emailOf(task.buyerId))
        sender.send(task.id, email)
        sent.record(task.id, task.kind, email, Instant.now(clock))
        return true
    }

    private companion object {
        val log = LoggerFactory.getLogger(EmailDelivery::class.java)
    }
}
