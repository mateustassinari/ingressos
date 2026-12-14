package br.com.ingressos.notification.application

import br.com.ingressos.notification.domain.Email
import br.com.ingressos.notification.domain.EmailKind
import br.com.ingressos.notification.domain.EmailTask
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class EmailDeliveryTest {

    private val now = Instant.parse("2027-02-01T12:00:00Z")
    private val sender = RecordingSender()
    private val sent = InMemorySentEmails()
    private val delivery = EmailDelivery(
        object : RecipientDirectory {
            override fun emailOf(buyerId: UUID) = "$buyerId@exemplo.invalid"
        },
        sender,
        sent,
        Clock.fixed(now, ZoneOffset.UTC),
    )

    private fun task() =
        EmailTask(UUID.randomUUID(), EmailKind.ORDER_CONFIRMED, UUID.randomUUID(), UUID.randomUUID(), 100)

    @Test
    fun sendsAndRecords() {
        val task = task()

        assertThat(delivery.deliver(task)).isTrue()

        assertThat(sender.sent.map { it.to }).containsExactly("${task.buyerId}@exemplo.invalid")
        assertThat(sent.records).containsEntry(task.id, now)
    }

    @Test
    fun repeatedTaskIsNotSentAgain() {
        val task = task()
        delivery.deliver(task)

        assertThat(delivery.deliver(task)).isFalse()

        assertThat(sender.sent).hasSize(1)
    }

    /** Sem registro, a tarefa volta para a fila e é tentada de novo. */
    @Test
    fun failedSendIsNotRecorded() {
        val task = task()
        sender.failing = true

        assertThatThrownBy { delivery.deliver(task) }.isInstanceOf(IllegalStateException::class.java)

        assertThat(sent.records).isEmpty()
    }

    private class RecordingSender : EmailSender {
        val sent = mutableListOf<Email>()
        var failing = false

        override fun send(notificationId: UUID, email: Email) {
            check(!failing) { "provedor fora do ar" }
            sent += email
        }
    }

    private class InMemorySentEmails : SentEmails {
        val records = mutableMapOf<UUID, Instant>()

        override fun contains(notificationId: UUID) = notificationId in records

        override fun record(notificationId: UUID, kind: EmailKind, email: Email, sentAt: Instant) {
            records.putIfAbsent(notificationId, sentAt)
        }
    }
}
