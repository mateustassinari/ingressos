package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;

/** Vagas num setor de pista: só a quantidade, porque não há lugar marcado. */
public record StandingRequest(EventDayId eventDayId, String section, int quantity) implements TicketRequest {

    public StandingRequest {
        section = section.strip();
        if (section.isEmpty()) {
            throw new DomainRuleViolation("Informe o setor");
        }
        if (quantity < 1 || quantity > SeatRequest.MAX_SEATS_PER_REQUEST) {
            throw new DomainRuleViolation("Peça de 1 a " + SeatRequest.MAX_SEATS_PER_REQUEST + " ingressos por vez");
        }
    }
}
