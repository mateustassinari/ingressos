package br.com.ingressos.shared;

/** O recurso pedido não existe (ou não é visível para quem pediu). A borda HTTP devolve 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
