package br.com.ingressos.notification.adapter.email

import br.com.ingressos.notification.application.EmailSender
import br.com.ingressos.notification.domain.Email
import java.util.UUID
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/** Provedor de e-mail falso: só escreve no log. O envio de verdade (SMTP ou SES) fica atrás da mesma porta. */
@Component
class LoggingEmailSender : EmailSender {

    override fun send(notificationId: UUID, email: Email) {
        log.info("E-mail falso {} para {}: {}", notificationId, email.to, email.subject)
    }

    private companion object {
        val log = LoggerFactory.getLogger(LoggingEmailSender::class.java)
    }
}
