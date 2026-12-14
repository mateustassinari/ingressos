package br.com.ingressos.principal.checkout.domain;

import java.util.UUID;

/** Comprador: a conta que paga. É o mesmo id que o Inventário guarda na reserva. */
public record BuyerId(UUID value) {
}
