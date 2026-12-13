package br.com.ingressos.inventory.domain;

/** Reserva liberada antes do prazo; os assentos voltaram ao estoque. */
public record HoldReleased(HoldId holdId, EventDayId eventDayId, Reason reason) implements InventoryDomainEvent {

    public enum Reason {
        /** O comprador desistiu (por exemplo, depois de uma reserva parcial). */
        BUYER_GAVE_UP,
        /** O PSP recusou o pagamento, e o Checkout mandou liberar. */
        PAYMENT_FAILED
    }
}
