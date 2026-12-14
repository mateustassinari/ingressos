package br.com.ingressos.notification.adapter.sqs

import br.com.ingressos.notification.application.EmailQueue
import br.com.ingressos.notification.domain.EmailTask
import org.springframework.stereotype.Component
import software.amazon.awssdk.services.sqs.SqsClient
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
        sqs.sendMessage { it.queueUrl(queue.value).messageBody(body) }
    }
}
