package br.com.ingressos.principal.checkout.domain;

import java.util.UUID;

public record OrderId(UUID value) {

    public static OrderId random() {
        return new OrderId(UUID.randomUUID());
    }
}
