package br.com.ingressos.queue.application;

/** A pessoa confirmou presença sem ter sido chamada, ou depois do prazo. */
public class NotYourTurnException extends RuntimeException {

    public NotYourTurnException() {
        super("Não é a sua vez, ou o prazo para confirmar já passou.");
    }
}
