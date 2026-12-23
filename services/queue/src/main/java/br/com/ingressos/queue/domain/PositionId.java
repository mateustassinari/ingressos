package br.com.ingressos.queue.domain;

import java.util.UUID;

public record PositionId(UUID value) {

    public static PositionId random() {
        return new PositionId(UUID.randomUUID());
    }
}
