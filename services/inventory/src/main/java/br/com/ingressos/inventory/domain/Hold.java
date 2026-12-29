package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

/**
 * Reserva: os assentos ou as vagas de pista obtidos, cada um com o preço do lote em que foi pego, e o prazo para pagar.
 *
 * <p>Pode ser parcial (ADR 2): quem pede F10 a F13 e consegue três recebe "3 de 4" e decide se segue,
 * libera e tenta de novo, ou desiste. Na pista é igual: quem pede quatro vagas e só encontra três fica com três.
 *
 * @param seats os assentos obtidos; vazia na pista
 * @param standing o preço de cada vaga de pista obtida; vazia no numerado
 */
public record Hold(HoldId id, BuyerId buyer, TicketRequest request, List<PricedSeat> seats, List<Money> standing,
        Instant expiresAt, HoldStatus status) {

    public Hold {
        seats = seats.stream().sorted().toList();
        standing = List.copyOf(standing);
        switch (request) {
            case SeatRequest asked -> {
                if (seats.isEmpty() || !standing.isEmpty()) {
                    throw new DomainRuleViolation("Uma reserva precisa de ao menos um assento obtido");
                }
                if (!asked.seats().containsAll(seats.stream().map(PricedSeat::seat).toList())) {
                    throw new DomainRuleViolation("A reserva só pode conter assentos que foram pedidos");
                }
            }
            case StandingRequest asked -> {
                if (standing.isEmpty() || !seats.isEmpty()) {
                    throw new DomainRuleViolation("Uma reserva de pista precisa de ao menos uma vaga obtida");
                }
                if (standing.size() > asked.quantity()) {
                    throw new DomainRuleViolation("A reserva não pode ter mais vagas do que foram pedidas");
                }
            }
        }
    }

    /** Reserva de assentos. */
    public Hold(HoldId id, BuyerId buyer, SeatRequest request, List<PricedSeat> seats, Instant expiresAt,
            HoldStatus status) {
        this(id, buyer, request, seats, List.of(), expiresAt, status);
    }

    /** Reserva de pista. */
    public static Hold standing(HoldId id, BuyerId buyer, StandingRequest request, List<Money> prices,
            Instant expiresAt, HoldStatus status) {
        return new Hold(id, buyer, request, List.of(), prices, expiresAt, status);
    }

    /** Os assentos pedidos; vazia na pista. */
    public List<SeatLabel> requestedSeats() {
        return request instanceof SeatRequest asked ? asked.seats() : List.of();
    }

    /** Os assentos obtidos, em ordem; vazia na pista. */
    public List<SeatLabel> obtained() {
        return seats.stream().map(PricedSeat::seat).toList();
    }

    /** Quantos ingressos a reserva tem, com ou sem lugar marcado. */
    public int quantity() {
        return seats.size() + standing.size();
    }

    public boolean isPartial() {
        return quantity() < request.quantity();
    }

    /** A soma dos preços dos ingressos. */
    public Money total() {
        long cents = Stream.concat(seats.stream().map(PricedSeat::price), standing.stream())
                .mapToLong(Money::cents).reduce(0, Math::addExact);
        return Money.ofCents(cents);
    }
}
