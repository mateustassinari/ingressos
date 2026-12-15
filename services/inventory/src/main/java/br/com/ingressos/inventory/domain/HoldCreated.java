package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;

/** Reserva feita, com o preço de cada assento. Pedidos e obtidos diferentes: a reserva foi parcial. */
public record HoldCreated(HoldId holdId, BuyerId buyer, EventDayId eventDayId, String section,
        List<SeatLabel> requested, List<PricedSeat> obtained, Money total, Instant expiresAt)
        implements InventoryDomainEvent {

    public HoldCreated {
        requested = List.copyOf(requested);
        obtained = List.copyOf(obtained);
    }

    public static HoldCreated of(Hold hold) {
        return new HoldCreated(hold.id(), hold.buyer(), hold.request().eventDayId(), hold.request().section(),
                hold.request().seats(), hold.seats(), hold.total(), hold.expiresAt());
    }
}
