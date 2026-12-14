package br.com.ingressos.principal.checkout.application;

/** Já existe um pedido para esta reserva, criado com outra Idempotency-Key. A borda HTTP devolve 409. */
public class OrderForHoldExistsException extends RuntimeException {

    public OrderForHoldExistsException(String message) {
        super(message);
    }
}
