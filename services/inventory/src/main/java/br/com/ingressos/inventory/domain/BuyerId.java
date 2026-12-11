package br.com.ingressos.inventory.domain;

import java.util.UUID;

/** Comprador: a conta verificada que paga. Vem do token da fila, nunca do corpo da requisição. */
public record BuyerId(UUID value) {

    public static BuyerId random() {
        return new BuyerId(UUID.randomUUID());
    }
}
