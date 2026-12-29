package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;

/** Reserva feita, com o preço de cada assento ou vaga de pista. Pedidos e obtidos diferentes: a reserva foi parcial. */
public record HoldCreated(HoldId holdId, BuyerId buyer, EventDayId eventDayId, String section,
        List<SeatLabel> requested, List<PricedSeat> obtained, StandingTickets standing, Money total, Instant expiresAt)
        implements InventoryDomainEvent {

    public HoldCreated {
        requested = List.copyOf(requested);
        obtained = List.copyOf(obtained);
    }

    /** As vagas de pista: quantas foram pedidas e o preço de cada uma obtida. Zero e vazia no numerado. */
    public record StandingTickets(int requested, List<Money> prices) {

        public StandingTickets {
            prices = List.copyOf(prices);
        }
    }

    /** Quantos ingressos foram reservados. */
    public int quantity() {
        return obtained.size() + standing.prices().size();
    }

    public static HoldCreated of(Hold hold) {
        return new HoldCreated(hold.id(), hold.buyer(), hold.request().eventDayId(), hold.request().section(),
                hold.requestedSeats(), hold.seats(),
                new StandingTickets(hold.request() instanceof StandingRequest asked ? asked.quantity() : 0, hold.standing()),
                hold.total(), hold.expiresAt());
    }
}
