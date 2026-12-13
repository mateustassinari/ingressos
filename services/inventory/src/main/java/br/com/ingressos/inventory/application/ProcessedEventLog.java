package br.com.ingressos.inventory.application;

import java.util.UUID;

/** Porta: os eventos de outros serviços que o Inventário já processou. */
public interface ProcessedEventLog {

    /**
     * Registra o evento, dentro da transação que aplica o efeito dele.
     *
     * @return true na primeira vez; false se é uma repetição e deve ser ignorada
     */
    boolean firstTime(String consumer, UUID eventId);
}
