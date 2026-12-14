package br.com.ingressos.notification.adapter.sqs

/** Endereço da fila de e-mails, descoberto pelo nome quando o serviço sobe. */
data class EmailQueueUrl(val value: String)
