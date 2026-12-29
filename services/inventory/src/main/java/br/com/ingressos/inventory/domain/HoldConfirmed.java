package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.Money;
import java.util.List;

/** Pagamento confirmado: os ingressos da reserva foram vendidos. {@code standing}: quantos são de pista. */
public record HoldConfirmed(HoldId holdId, EventDayId eventDayId, BuyerId buyer, String section,
        List<SeatLabel> seats, int standing, Money total) implements InventoryDomainEvent {

    public HoldConfirmed {
        seats = List.copyOf(seats);
    }

    /** Quantos ingressos foram vendidos. */
    public int quantity() {
        return seats.size() + standing;
    }

    public static HoldConfirmed of(Hold hold) {
        return new HoldConfirmed(hold.id(), hold.request().eventDayId(), hold.buyer(), hold.request().section(),
                hold.obtained(), hold.standing().size(), hold.total());
    }
}
