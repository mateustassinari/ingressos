package br.com.ingressos.queue.application;

import java.time.Instant;

/** A sala ainda não abriu. Ninguém ganha lugar antes da hora. */
public class WaitingRoomClosedException extends RuntimeException {

    private final Instant opensAt;

    public WaitingRoomClosedException(Instant opensAt) {
        super("A sala de espera ainda não abriu.");
        this.opensAt = opensAt;
    }

    public Instant opensAt() {
        return opensAt;
    }
}
