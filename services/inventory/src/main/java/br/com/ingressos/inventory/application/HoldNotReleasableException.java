package br.com.ingressos.inventory.application;

/** O comprador tentou liberar uma reserva com o pagamento em andamento ou já pago. A borda HTTP devolve 409. */
public class HoldNotReleasableException extends RuntimeException {

    public HoldNotReleasableException(String message) {
        super(message);
    }
}
