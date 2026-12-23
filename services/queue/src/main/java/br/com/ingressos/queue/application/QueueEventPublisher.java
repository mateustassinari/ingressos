package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.QueuePositionAssigned;

/** Porta: publica os eventos da Fila. Chamada dentro da transação que muda a posição. */
public interface QueueEventPublisher {

    void publish(QueuePositionAssigned event);
}
