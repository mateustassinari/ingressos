package br.com.ingressos.architecture.fixtures.clock.domain;

import java.time.Instant;

/** Viola: lê o relógio do sistema; o prazo não dá para testar sem esperar. */
public class HoldWithSystemClock {

    public Instant expiresAt() {
        return Instant.now().plusSeconds(600);
    }
}
