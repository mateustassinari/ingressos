package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;

/** Reserva feita, com preço travado. Pedidos e obtidos diferentes: a reserva foi parcial. */
public record HoldCreated(HoldId holdId, BuyerId buyer, EventDayId eventDayId, String section,
        List<SeatLabel> requested, List<SeatLabel> obtained, Money lockedPrice, Instant expiresAt)
        implements InventoryDomainEvent {

    public HoldCreated {
        requested = List.copyOf(requested);
        obtained = List.copyOf(obtained);
    }

    public static HoldCreated of(Hold hold) {
        return new HoldCreated(hold.id(), hold.buyer(), hold.request().eventDayId(), hold.request().section(),
                hold.request().seats(), hold.obtained(), hold.lockedPrice(), hold.expiresAt());
    }
}
