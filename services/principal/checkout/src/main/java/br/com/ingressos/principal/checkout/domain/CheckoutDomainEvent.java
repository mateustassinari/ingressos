package br.com.ingressos.principal.checkout.domain;

/** Fatos que o Checkout anuncia para o resto do sistema. Selado: a lista fica completa aqui. */
public sealed interface CheckoutDomainEvent permits OrderPaid, RefundIssued {

    OrderId orderId();
}
