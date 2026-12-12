package br.com.ingressos.inventory.application;

/** A mesma Idempotency-Key veio com outro pedido. A borda HTTP devolve 422. */
public class IdempotencyKeyReusedException extends RuntimeException {

    public IdempotencyKeyReusedException(String message) {
        super(message);
    }
}
