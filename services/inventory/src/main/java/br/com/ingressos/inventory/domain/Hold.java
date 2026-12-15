package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;

/**
 * Reserva: os assentos obtidos, cada um com o preço do lote em que foi pego, e o prazo para pagar.
 *
 * <p>Pode ser parcial (ADR 2): quem pede F10 a F13 e consegue três recebe "3 de 4" e decide se segue,
 * libera e tenta de novo, ou desiste.
 */
public record Hold(HoldId id, BuyerId buyer, SeatRequest request, List<PricedSeat> seats, Instant expiresAt,
        HoldStatus status) {

    public Hold {
        seats = seats.stream().sorted().toList();
        if (seats.isEmpty()) {
            throw new DomainRuleViolation("Uma reserva precisa de ao menos um assento obtido");
        }
        if (!request.seats().containsAll(seats.stream().map(PricedSeat::seat).toList())) {
            throw new DomainRuleViolation("A reserva só pode conter assentos que foram pedidos");
        }
    }

    /** Os assentos obtidos, em ordem. */
    public List<SeatLabel> obtained() {
        return seats.stream().map(PricedSeat::seat).toList();
    }

    public boolean isPartial() {
        return seats.size() < request.seats().size();
    }

    /** A soma dos preços dos assentos. */
    public Money total() {
        long cents = 0;
        for (PricedSeat seat : seats) {
            cents = Math.addExact(cents, seat.price().cents());
        }
        return Money.ofCents(cents);
    }
}
