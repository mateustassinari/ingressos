package br.com.ingressos.outbox;

/**
 * Cabeçalhos de toda mensagem de evento. O corpo é o JSON do evento; o tipo e a versão ficam aqui,
 * para o consumidor decidir se lê a mensagem sem abrir o corpo.
 */
public final class OutboxHeaders {

    /** Id único do evento: é o que o consumidor guarda para ignorar uma repetição. */
    public static final String EVENT_ID = "event-id";
    /** Nome do evento no código, como {@code EventDayPublished}. */
    public static final String EVENT_TYPE = "event-type";
    /** Versão do contrato do evento: muda quando o JSON muda de forma incompatível. */
    public static final String EVENT_VERSION = "event-version";

    private OutboxHeaders() {
    }
}
