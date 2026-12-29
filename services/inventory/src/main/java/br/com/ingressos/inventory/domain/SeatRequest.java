package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.util.HashSet;
import java.util.List;

/**
 * O que o comprador pediu: alguns assentos de um setor numerado de uma sessão.
 * As regras aqui são de formato do pedido; se os assentos estão livres, só o estoque responde.
 */
public record SeatRequest(EventDayId eventDayId, String section, List<SeatLabel> seats)
        implements TicketRequest {

    /** Teto de assentos num único pedido (quantos uma conta pode ter na sessão é o {@link PurchaseLimit}). */
    public static final int MAX_SEATS_PER_REQUEST = 6;

    public SeatRequest {
        section = section.strip();
        seats = List.copyOf(seats);
        if (section.isEmpty()) {
            throw new DomainRuleViolation("Informe o setor");
        }
        if (seats.isEmpty() || seats.size() > MAX_SEATS_PER_REQUEST) {
            throw new DomainRuleViolation("Peça de 1 a " + MAX_SEATS_PER_REQUEST + " assentos por vez");
        }
        if (new HashSet<>(seats).size() != seats.size()) {
            throw new DomainRuleViolation("O mesmo assento aparece mais de uma vez no pedido");
        }
    }

    @Override
    public int quantity() {
        return seats.size();
    }
}
