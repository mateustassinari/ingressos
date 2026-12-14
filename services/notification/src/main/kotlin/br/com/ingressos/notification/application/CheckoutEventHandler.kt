package br.com.ingressos.notification.application

import br.com.ingressos.notification.domain.CheckoutEvent
import br.com.ingressos.notification.domain.EmailTask
import org.springframework.stereotype.Service

/**
 * Transforma o evento em tarefa e a coloca na fila. Nada é enviado aqui: o envio é lento e falha de
 * vez em quando, e ficaria segurando a leitura do tópico. Na fila, cada e-mail tem as próprias novas
 * tentativas e a própria DLQ.
 */
@Service
class CheckoutEventHandler(private val queue: EmailQueue) {

    fun handle(event: CheckoutEvent) {
        queue.enqueue(EmailTask.of(event))
    }
}
