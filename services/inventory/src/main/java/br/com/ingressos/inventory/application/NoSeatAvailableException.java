package br.com.ingressos.inventory.application;

/** Nenhum dos assentos pedidos estava livre. Nada é reservado; a borda HTTP devolve 409. */
public class NoSeatAvailableException extends RuntimeException {

    public NoSeatAvailableException(String message) {
        super(message);
    }
}
