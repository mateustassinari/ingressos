package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.Money;

/** Um assento da reserva com o preço do lote em que ele foi pego. */
public record PricedSeat(SeatLabel seat, Money price) implements Comparable<PricedSeat> {

    @Override
    public int compareTo(PricedSeat other) {
        return seat.compareTo(other.seat);
    }
}
