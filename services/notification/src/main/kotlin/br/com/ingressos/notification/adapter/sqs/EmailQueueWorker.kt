package br.com.ingressos.notification.adapter.sqs

import br.com.ingressos.notification.application.EmailDelivery
import br.com.ingressos.notification.config.EmailQueueProperties
import br.com.ingressos.telemetry.CommittedMetrics
import br.com.ingressos.telemetry.StoredTrace
import br.com.ingressos.telemetry.TraceTags
import io.micrometer.observation.Observation
import io.micrometer.observation.ObservationRegistry
import java.time.Duration
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component
import software.amazon.awssdk.services.sqs.SqsClient
import software.amazon.awssdk.services.sqs.model.Message
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName
import tools.jackson.databind.json.JsonMapper

/**
 * Lê a fila de e-mails e envia cada um.
 *
 * Como o SQS garante a nova tentativa: a mensagem recebida fica escondida dos outros leitores por um
 * tempo. Se o envio dá certo, ela é apagada. Se falha, ela não é apagada e volta para a fila depois de
 * uma espera que dobra a cada tentativa. Na terceira entrega sem sucesso, o próprio SQS a move para a
 * DLQ (configuração da fila, em infra/elasticmq). Se o serviço cair no meio, a mensagem também volta.
 */
@Component
@ConditionalOnBooleanProperty("notification.email-queue.worker.enabled")
class EmailQueueWorker(
    private val sqs: SqsClient,
    private val queue: EmailQueueUrl,
    private val delivery: EmailDelivery,
    private val json: JsonMapper,
    private val observations: ObservationRegistry,
    metrics: CommittedMetrics,
    properties: EmailQueueProperties,
) : SmartLifecycle {

    private val waitTime = properties.worker.waitTime
    private val retryBaseDelay = properties.worker.retryBaseDelay
    private val sent = metrics.count("ingressos.emails", "result", "SENT")
    private val failed = metrics.count("ingressos.emails", "result", "FAILED")

    @Volatile
    private var running = false
    private var thread: Thread? = null

    override fun start() {
        running = true
        thread = Thread.ofVirtual().name("email-queue-worker").start(::loop)
    }

    /** Para de pedir mensagens e espera a leitura em curso terminar (no máximo, uma espera longa). */
    override fun stop() {
        running = false
        thread?.join(waitTime.plusSeconds(5))
    }

    override fun isRunning() = running

    private fun loop() {
        while (running) {
            try {
                pollOnce()
            } catch (e: Exception) {
                // SQS fora do ar: espera um pouco e tenta de novo. As mensagens continuam na fila.
                log.warn("Falha ao ler a fila de e-mails", e)
                Thread.sleep(ERROR_PAUSE)
            }
        }
    }

    /** Uma leitura da fila: espera até [waitTime] por mensagens e processa as que chegarem. */
    fun pollOnce(): Int {
        val messages = sqs.receiveMessage {
            it.queueUrl(queue.value)
                .maxNumberOfMessages(10)
                .waitTimeSeconds(waitTime.toSeconds().toInt())
                .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                .messageAttributeNames(StoredTrace.HEADER)
        }.messages()
        messages.forEach { message ->
            // Tudo o que acontecer com a mensagem, inclusive o aviso de uma falha, fica no rastro do evento (ADR 15).
            StoredTrace.resume(message.messageAttributes()[StoredTrace.HEADER]?.stringValue()) { process(message) }
        }
        return messages.size
    }

    private fun process(message: Message) {
        try {
            deliver(message)
            sqs.deleteMessage { it.queueUrl(queue.value).receiptHandle(message.receiptHandle()) }
        } catch (e: Exception) {
            failed.add()
            val attempt = message.attributes()[MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT]
                ?.toIntOrNull() ?: 1
            val delay = retryDelay(retryBaseDelay, attempt)
            log.warn("Envio do e-mail falhou na tentativa {}; volta para a fila em {}", attempt, delay, e)
            sqs.changeMessageVisibility {
                it.queueUrl(queue.value)
                    .receiptHandle(message.receiptHandle())
                    .visibilityTimeout(delay.toSeconds().toInt())
            }
        }
    }

    /** Cada tentativa é uma etapa do mesmo rastro; a que falhou aparece com o erro. */
    private fun deliver(message: Message) {
        Observation.createNotStarted("email.delivery", observations).observe {
            val task = json.readValue(message.body(), EmailTaskMessage::class.java).toTask()
            TraceTags.order(task.orderId)
            if (delivery.deliver(task)) {
                sent.add()
            }
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(EmailQueueWorker::class.java)
        private val ERROR_PAUSE: Duration = Duration.ofSeconds(1)

        /** O SQS aceita esconder a mensagem por, no máximo, 12 horas. */
        private val MAX_DELAY: Duration = Duration.ofHours(12)

        /** Espera antes da próxima tentativa: base, 2 × base, 4 × base..., até 12 horas. */
        fun retryDelay(base: Duration, attempt: Int): Duration {
            val doublings = (attempt - 1).coerceIn(0, 30)
            val delay = base.multipliedBy(1L shl doublings)
            return if (delay > MAX_DELAY) MAX_DELAY else delay
        }
    }
}
