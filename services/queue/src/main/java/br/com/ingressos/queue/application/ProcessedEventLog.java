package br.com.ingressos.queue.application;

import java.util.UUID;

/** Porta: os eventos de outros serviços que a Fila já processou. */
public interface ProcessedEventLog {

    /**
     * Registra o evento, dentro da transação que aplica o efeito dele.
     *
     * @return true na primeira vez; false se é uma repetição e deve ser ignorada
     */
    boolean firstTime(String consumer, UUID eventId);
}
