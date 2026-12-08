package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;

/**
 * Reserva: os assentos obtidos, com o preço travado no momento da reserva e o prazo para pagar.
 *
 * <p>Pode ser parcial (ADR 2): quem pede F10 a F13 e consegue três recebe "3 de 4" e decide se segue,
 * libera e tenta de novo, ou desiste.
 */
public record Hold(HoldId id, BuyerId buyer, SeatRequest request, List<SeatLabel> obtained, Money lockedPrice,
        Instant expiresAt, HoldStatus status) {

    public Hold {
        obtained = obtained.stream().sorted().toList();
        if (obtained.isEmpty()) {
            throw new DomainRuleViolation("Uma reserva precisa de ao menos um assento obtido");
        }
        if (!request.seats().containsAll(obtained)) {
            throw new DomainRuleViolation("A reserva só pode conter assentos que foram pedidos");
        }
    }

    public boolean isPartial() {
        return obtained.size() < request.seats().size();
    }

    /** Preço travado vezes a quantidade de assentos obtidos. */
    public Money total() {
        return Money.ofCents(Math.multiplyExact(lockedPrice.cents(), obtained.size()));
    }
}
