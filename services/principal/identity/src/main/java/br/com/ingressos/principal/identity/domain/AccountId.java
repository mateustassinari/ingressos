package br.com.ingressos.principal.identity.domain;

import java.util.UUID;

/** O único dado da conta que os outros contextos conhecem (ADR 8). */
public record AccountId(UUID value) {

    public static AccountId random() {
        return new AccountId(UUID.randomUUID());
    }
}
