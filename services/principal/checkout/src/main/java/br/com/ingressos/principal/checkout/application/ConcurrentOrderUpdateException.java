package br.com.ingressos.principal.checkout.application;

/** Outra thread avançou o pedido depois que ele foi lido: a gravação foi recusada, e a saga relê. */
public class ConcurrentOrderUpdateException extends RuntimeException {

    public ConcurrentOrderUpdateException(String message) {
        super(message);
    }
}
