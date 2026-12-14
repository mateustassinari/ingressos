package br.com.ingressos.notification.adapter.messaging

/** A mensagem não segue o contrato do evento. Tentar de novo não adianta: vai direto para a DLQ. */
class MalformedEventException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
