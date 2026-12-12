package br.com.ingressos.inventory.application;

/** Reserva que não existe ou é de outro comprador; os dois casos respondem igual (404). */
public class HoldNotFoundException extends RuntimeException {

    public HoldNotFoundException(String message) {
        super(message);
    }
}
