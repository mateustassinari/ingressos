package br.com.ingressos.inventory.domain;

/** Reserva liberada antes do prazo; os assentos voltaram ao estoque. */
public record HoldReleased(HoldId holdId, Reason reason) implements InventoryDomainEvent {

    public enum Reason {
        /** O comprador desistiu (por exemplo, depois de uma reserva parcial). */
        BUYER_GAVE_UP
    }
}
