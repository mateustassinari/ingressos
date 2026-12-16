package br.com.ingressos.demo.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Porta: uma instalação do Inventário (a correta ou a ingênua). */
public interface Inventory {

    /** Reserva em nome de um comprador novo. Vazio: recusada, porque os assentos já foram tomados. */
    Optional<Hold> reserve(UUID eventDayId, String section, List<String> seats);

    /** O pagamento da reserva foi aprovado: os mesmos dois passos do Checkout, e os assentos ficam vendidos. */
    void pay(Hold hold);

    /** O mapa de assentos como o Inventário devolve (JSON); vazio enquanto o estoque da sessão não chegou. */
    Optional<String> seatMap(UUID eventDayId);

    /** Uma reserva aceita, o comprador dela e quando ela vence se ninguém pagar. */
    record Hold(UUID id, UUID buyer, Instant expiresAt) {
    }
}
