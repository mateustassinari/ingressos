package br.com.ingressos.architecture.fixtures.domainok.domain;

import java.time.Clock;
import java.time.Instant;

/** Exemplo que cumpre as regras: Java puro e tempo vindo do Clock. */
public class Seat {

    public Instant holdUntil(Clock clock) {
        return Instant.now(clock).plusSeconds(600);
    }
}
