package br.com.ingressos.principal.catalog.domain;

import java.util.UUID;

public record EventId(UUID value) {

    public static EventId random() {
        return new EventId(UUID.randomUUID());
    }
}
