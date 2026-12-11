package br.com.ingressos.inventory.application;

/** O token da fila está ausente, malformado ou não vale. A borda HTTP devolve 401. */
public class InvalidAdmissionTokenException extends RuntimeException {

    public InvalidAdmissionTokenException(String message) {
        super(message);
    }
}
