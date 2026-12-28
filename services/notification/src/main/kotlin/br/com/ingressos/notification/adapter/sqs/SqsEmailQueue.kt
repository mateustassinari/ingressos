package br.com.ingressos.notification.adapter.sqs

import br.com.ingressos.notification.application.EmailQueue
import br.com.ingressos.notification.domain.EmailTask
import br.com.ingressos.telemetry.StoredTrace
import org.springframework.stereotype.Component
import software.amazon.awssdk.services.sqs.SqsClient
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue
import tools.jackson.databind.json.JsonMapper

/** Coloca a tarefa na fila do SQS. Se o SQS estiver fora, a exceção sobe, e o consumo do evento é repetido. */
@Component
class SqsEmailQueue(
    private val sqs: SqsClient,
    private val queue: EmailQueueUrl,
    private val json: JsonMapper,
) : EmailQueue {

    override fun enqueue(task: EmailTask) {
        val body = json.writeValueAsString(EmailTaskMessage.of(task))
        sqs.sendMessage { message ->
            message.queueUrl(queue.value).messageBody(body)
            // O envio do e-mail, feito depois, continua o rastro do evento (ADR 15).
            StoredTrace.current()?.let { trace ->
                message.messageAttributes(
                    mapOf(StoredTrace.HEADER to MessageAttributeValue.builder().dataType("String").stringValue(trace).build()),
                )
            }
        }
    }
}
