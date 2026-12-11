package br.com.ingressos.inventory.domain;

import java.util.UUID;

public record EventDayId(UUID value) {

    public static EventDayId random() {
        return new EventDayId(UUID.randomUUID());
    }
}
