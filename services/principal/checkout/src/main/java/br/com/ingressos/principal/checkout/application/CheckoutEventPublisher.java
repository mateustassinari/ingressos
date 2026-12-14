package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.domain.CheckoutDomainEvent;

/** Porta de saída: anuncia os fatos do Checkout, na mesma transação da mudança no pedido. */
public interface CheckoutEventPublisher {

    void publish(CheckoutDomainEvent event);
}
