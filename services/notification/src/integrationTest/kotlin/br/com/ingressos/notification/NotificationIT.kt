package br.com.ingressos.notification

import br.com.ingressos.notification.adapter.sqs.EmailQueueUrl
import br.com.ingressos.notification.application.EmailSender
import br.com.ingressos.notification.config.KafkaConfig
import br.com.ingressos.notification.domain.Email
import br.com.ingressos.notification.domain.EmailKind
import br.com.ingressos.notification.domain.EmailTask
import br.com.ingressos.outbox.OutboxHeaders
import br.com.ingressos.testing.Containers
import br.com.ingressos.testing.PostgresTestConfiguration
import br.com.ingressos.testing.RedpandaTestConfiguration
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.TopicPartition
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.kafka.core.ConsumerFactory
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import software.amazon.awssdk.services.sqs.SqsClient
import software.amazon.awssdk.services.sqs.model.QueueAttributeName

/**
 * O caminho inteiro dentro da Notificação, com Postgres, Redpanda e o ElasticMQ configurado com as
 * mesmas filas do Compose: evento no tópico, tarefa na fila, e-mail enviado uma vez só.
 */
@SpringBootTest(
    properties = [
        // Leituras curtas e nova tentativa na hora: o teste não espera os 20 s nem as esperas crescentes.
        "notification.email-queue.worker.wait-time=PT1S",
        "notification.email-queue.worker.retry-base-delay=PT0S",
    ],
)
@Import(PostgresTestConfiguration::class, RedpandaTestConfiguration::class, NotificationIT.TestEmail::class)
class NotificationIT {

    @Autowired
    private lateinit var kafka: KafkaTemplate<String, String>

    @Autowired
    private lateinit var consumers: ConsumerFactory<String, String>

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var sqs: SqsClient

    @Autowired
    private lateinit var queue: EmailQueueUrl

    @Autowired
    private lateinit var sender: RecordingEmailSender

    @Test
    fun orderPaidBecomesAnEmail() {
        val event = UUID.randomUUID()
        val order = UUID.randomUUID()
        val buyer = UUID.randomUUID()

        send(event, "OrderPaid", contract("order-paid", order, buyer))

        val id = EmailTask.idFor(event, EmailKind.ORDER_CONFIRMED)
        await().atMost(Duration.ofSeconds(20)).until { sentRows(id) == 1L }
        val email = sender.emails.getValue(id)
        assertThat(email.to).isEqualTo("comprador-$buyer@exemplo.invalid")
        assertThat(email.subject).isEqualTo("Pedido ${order.toString().take(8)} confirmado")
        assertThat(email.body).contains("R$ 600,00")
    }

    @Test
    fun refundIssuedBecomesAnEmail() {
        val event = UUID.randomUUID()

        send(event, "RefundIssued", contract("refund-issued", UUID.randomUUID(), UUID.randomUUID()))

        val id = EmailTask.idFor(event, EmailKind.REFUND_ISSUED)
        await().atMost(Duration.ofSeconds(20)).until { sentRows(id) == 1L }
    }

    /** O Redpanda entrega pelo menos uma vez: o mesmo evento duas vezes vira duas tarefas iguais, e um e-mail. */
    @Test
    fun repeatedEventSendsOneEmail() {
        val event = UUID.randomUUID()
        val payload = contract("order-paid", UUID.randomUUID(), UUID.randomUUID())

        val marker = UUID.randomUUID()

        send(event, "OrderPaid", payload)
        send(event, "OrderPaid", payload)
        send(marker, "OrderPaid", contract("order-paid", UUID.randomUUID(), UUID.randomUUID()))

        // Mesma partição: quando o e-mail do marcador sai, as duas tarefas repetidas já foram enfileiradas.
        // Com a fila vazia, as duas também já foram lidas, e a segunda foi reconhecida como repetição.
        await().atMost(Duration.ofSeconds(20))
            .until { sentRows(EmailTask.idFor(marker, EmailKind.ORDER_CONFIRMED)) == 1L }
        await().atMost(Duration.ofSeconds(20)).until { messagesIn(queue.value) == 0 }
        val id = EmailTask.idFor(event, EmailKind.ORDER_CONFIRMED)
        assertThat(sentRows(id)).isEqualTo(1L)
        assertThat(sender.attempts(id)).isEqualTo(1)
    }

    /** O envio falha sempre: três entregas, e a mensagem vai para a DLQ do SQS. */
    @Test
    fun emailThatKeepsFailingEndsInTheQueueDlq() {
        val event = UUID.randomUUID()
        val buyer = UUID.randomUUID()
        sender.failFor("comprador-$buyer@exemplo.invalid")

        send(event, "OrderPaid", contract("order-paid", UUID.randomUUID(), buyer))

        val id = EmailTask.idFor(event, EmailKind.ORDER_CONFIRMED)
        await().atMost(Duration.ofSeconds(30)).until { dlqTaskIds().contains(id.toString()) }
        assertThat(sender.attempts(id)).isEqualTo(3)
        assertThat(sentRows(id)).isZero()
    }

    @Test
    fun eventWithoutARequiredFieldGoesToTheKafkaDlq() {
        val event = UUID.randomUUID()

        send(event, "OrderPaid", """{"orderId": "${UUID.randomUUID()}", "buyerId": "${UUID.randomUUID()}"}""")

        await().atMost(Duration.ofSeconds(20)).until { kafkaDlqEventIds().contains(event.toString()) }
    }

    @Test
    fun otherEventTypesAreIgnored() {
        val ignored = UUID.randomUUID()
        val marker = UUID.randomUUID()

        send(ignored, "SomethingElse", "{}")
        send(marker, "OrderPaid", contract("order-paid", UUID.randomUUID(), UUID.randomUUID()))

        // Mesma chave e mesma partição: quando o marcador sai, o evento anterior já foi lido.
        await().atMost(Duration.ofSeconds(20))
            .until { sentRows(EmailTask.idFor(marker, EmailKind.ORDER_CONFIRMED)) == 1L }
        assertThat(kafkaDlqEventIds()).doesNotContain(ignored.toString())
    }

    /** O exemplo do contrato (libs/testing), com outro pedido e outro comprador, para cada teste ter os seus. */
    private fun contract(name: String, order: UUID, buyer: UUID): String {
        val file = javaClass.getResourceAsStream("/contracts/$name.v1.json")
        assertThat(file).`as`("arquivo de contrato em libs/testing").isNotNull()
        return file!!.use { String(it.readAllBytes(), Charsets.UTF_8) }
            .replace(CONTRACT_ORDER, order.toString())
            .replace(CONTRACT_BUYER, buyer.toString())
    }

    /** Todas as mensagens com a mesma chave: caem na mesma partição e são lidas em ordem. */
    private fun send(eventId: UUID, type: String, payload: String) {
        val record = ProducerRecord<String, String>("checkout.events", "same-key", payload)
        record.headers().add(OutboxHeaders.EVENT_ID, eventId.toString().toByteArray())
        record.headers().add(OutboxHeaders.EVENT_TYPE, type.toByteArray())
        record.headers().add(OutboxHeaders.EVENT_VERSION, "1".toByteArray())
        kafka.send(record).get()
    }

    private fun sentRows(id: UUID): Long =
        jdbc.sql("SELECT count(*) FROM sent_email WHERE notification_id = :id").param("id", id)
            .query(Long::class.java).single()

    /** Mensagens na fila, visíveis ou em processamento. */
    private fun messagesIn(queueUrl: String): Int {
        val attributes = sqs.getQueueAttributes {
            it.queueUrl(queueUrl).attributeNames(
                QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE,
            )
        }.attributes()
        return attributes.values.sumOf { it.toInt() }
    }

    /** Ids das tarefas na DLQ da fila. Lê sem apagar, e a mensagem volta a ficar visível na hora. */
    private fun dlqTaskIds(): List<String> {
        val dlq = sqs.getQueueUrl { it.queueName("notification-email-dlq") }.queueUrl()
        val messages = sqs.receiveMessage { it.queueUrl(dlq).maxNumberOfMessages(10).visibilityTimeout(0) }.messages()
        return messages.mapNotNull { ID.find(it.body())?.groupValues?.get(1) }
    }

    /** Ids dos eventos na DLQ do Kafka, lendo as partições direto, sem entrar num grupo. */
    private fun kafkaDlqEventIds(): List<String> {
        val ids = mutableListOf<String>()
        consumers.createConsumer("dlq-reader", null).use { consumer ->
            val partitions = consumer.partitionsFor(KafkaConfig.CHECKOUT_EVENTS_DLQ)
                .map { TopicPartition(KafkaConfig.CHECKOUT_EVENTS_DLQ, it.partition()) }
            consumer.assign(partitions)
            consumer.seekToBeginning(partitions)
            val end = consumer.endOffsets(partitions)
            while (partitions.any { consumer.position(it) < end.getValue(it) }) {
                for (record in consumer.poll(Duration.ofMillis(200))) {
                    record.headers().lastHeader(OutboxHeaders.EVENT_ID)?.let { ids += String(it.value()) }
                }
            }
        }
        return ids
    }

    /** Provedor de e-mail do teste: guarda o que foi enviado e falha, de propósito, para alguns endereços. */
    class RecordingEmailSender : EmailSender {
        val emails = ConcurrentHashMap<UUID, Email>()
        private val attempts = ConcurrentHashMap<UUID, AtomicInteger>()
        private val failing = ConcurrentHashMap.newKeySet<String>()

        fun failFor(recipient: String) {
            failing += recipient
        }

        fun attempts(id: UUID): Int = attempts[id]?.get() ?: 0

        override fun send(notificationId: UUID, email: Email) {
            attempts.computeIfAbsent(notificationId) { AtomicInteger() }.incrementAndGet()
            check(email.to !in failing) { "provedor recusou ${email.to}" }
            emails[notificationId] = email
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    class TestEmail {
        @Bean
        @Primary
        fun recordingEmailSender() = RecordingEmailSender()
    }

    companion object {
        private const val CONTRACT_ORDER = "5d2f8a10-3b4c-4d5e-8f60-718293a4b5c6"
        private const val CONTRACT_BUYER = "0e1f2a3b-4c5d-4e6f-8a7b-8c9d0e1f2a3b"
        private val ID = Regex("\"id\":\"([0-9a-f-]{36})\"")

        private val elasticmq = Containers.elasticmq(System.getProperty("elasticmq.config")).apply { start() }

        @JvmStatic
        @DynamicPropertySource
        fun sqs(registry: DynamicPropertyRegistry) {
            registry.add("notification.sqs.endpoint") {
                "http://${elasticmq.host}:${elasticmq.getMappedPort(Containers.ELASTICMQ_PORT)}"
            }
        }
    }
}
