package br.com.ingressos.architecture.fixtures.modules.checkout.api;

/** Evento publicado pelo checkout: pode ser usado por outros módulos. */
public record OrderPaid(String orderId) {
}
