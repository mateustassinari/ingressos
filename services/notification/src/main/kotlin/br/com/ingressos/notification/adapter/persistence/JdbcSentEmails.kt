package br.com.ingressos.notification.adapter.persistence

import br.com.ingressos.notification.application.SentEmails
import br.com.ingressos.notification.domain.Email
import br.com.ingressos.notification.domain.EmailKind
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

@Component
class JdbcSentEmails(private val jdbc: JdbcClient) : SentEmails {

    override fun contains(notificationId: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM sent_email WHERE notification_id = :id)")
            .param("id", notificationId)
            .query(Boolean::class.java)
            .single()

    /** A chave primária garante um registro por id; a segunda gravação não faz nada. */
    override fun record(notificationId: UUID, kind: EmailKind, email: Email, sentAt: Instant) {
        jdbc.sql(
            """
            INSERT INTO sent_email (notification_id, kind, recipient, subject, body, sent_at)
            VALUES (:id, :kind, :recipient, :subject, :body, :sentAt)
            ON CONFLICT (notification_id) DO NOTHING
            """.trimIndent(),
        )
            .param("id", notificationId)
            .param("kind", kind.name)
            .param("recipient", email.to)
            .param("subject", email.subject)
            .param("body", email.body)
            .param("sentAt", Timestamp.from(sentAt))
            .update()
    }
}
