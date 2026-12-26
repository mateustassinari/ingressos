package br.com.ingressos.principal.payment.application;

import br.com.ingressos.principal.payment.domain.PspHealthChanged;

/** Porta: publica os eventos do Pagamento. Chamada dentro da transação que grava a mudança. */
public interface PaymentEventPublisher {

    void publish(PspHealthChanged event);
}
