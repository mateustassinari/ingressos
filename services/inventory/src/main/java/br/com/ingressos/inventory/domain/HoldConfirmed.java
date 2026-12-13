package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.Money;
import java.util.List;

/** Pagamento confirmado: os assentos da reserva foram vendidos. */
public record HoldConfirmed(HoldId holdId, EventDayId eventDayId, BuyerId buyer, String section,
        List<SeatLabel> seats, Money total) implements InventoryDomainEvent {

    public HoldConfirmed {
        seats = List.copyOf(seats);
    }

    public static HoldConfirmed of(Hold hold) {
        return new HoldConfirmed(hold.id(), hold.request().eventDayId(), hold.buyer(), hold.request().section(),
                hold.obtained(), hold.total());
    }
}
