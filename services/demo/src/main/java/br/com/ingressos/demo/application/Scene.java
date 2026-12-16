package br.com.ingressos.demo.application;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Uma cena da demonstração, sobre uma sessão publicada só para ela.
 *
 * @param correct o que a instalação correta respondeu aos compradores
 * @param naive o que a instalação ingênua respondeu (só na cena do assento duplicado)
 * @param holdsExpireAt quando vence a reserva que não foi paga (cena do lote)
 */
public record Scene(UUID eventDayId, Kind kind, Status status, Tally correct, Tally naive,
        @Nullable Instant holdsExpireAt) {

    public enum Kind {
        /** 300 compradores ao mesmo tempo nas duas instalações, com os mesmos pedidos. */
        DUPLICATE_SEAT,
        /** Compras em sequência até o Lote 1 esgotar; a reserva não paga vence e o lote não volta. */
        TIER_DOES_NOT_RETURN
    }

    public enum Status { RUNNING, DONE }

    /** Pedidos aceitos, recusados (assentos já tomados) e que falharam (erro de rede ou do servidor). */
    public record Tally(int accepted, int rejected, int failed) {

        public static final Tally EMPTY = new Tally(0, 0, 0);
    }

    Scene done(Tally correct, Tally naive, @Nullable Instant holdsExpireAt) {
        return new Scene(eventDayId, kind, Status.DONE, correct, naive, holdsExpireAt);
    }
}
