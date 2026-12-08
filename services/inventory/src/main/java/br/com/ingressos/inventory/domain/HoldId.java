package br.com.ingressos.inventory.domain;

import java.util.UUID;

public record HoldId(UUID value) {

    public static HoldId random() {
        return new HoldId(UUID.randomUUID());
    }
}
