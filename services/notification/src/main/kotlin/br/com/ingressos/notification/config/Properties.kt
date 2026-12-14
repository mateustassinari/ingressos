package br.com.ingressos.notification.config

import java.time.Duration
import org.springframework.boot.context.properties.ConfigurationProperties

/** Onde está o SQS. Sem [endpoint], o cliente fala com o SQS da AWS na [region]. */
@ConfigurationProperties("notification.sqs")
data class SqsProperties(val endpoint: String?, val region: String)

@ConfigurationProperties("notification.email-queue")
data class EmailQueueProperties(val name: String, val worker: Worker) {

    data class Worker(val enabled: Boolean, val waitTime: Duration, val retryBaseDelay: Duration)
}
