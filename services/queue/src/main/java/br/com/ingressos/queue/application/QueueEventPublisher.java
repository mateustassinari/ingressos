package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.QueueDomainEvent;

/** Porta: publica os eventos da Fila. Chamada dentro da transação que muda a posição. */
public interface QueueEventPublisher {

    void publish(QueueDomainEvent event);
}
