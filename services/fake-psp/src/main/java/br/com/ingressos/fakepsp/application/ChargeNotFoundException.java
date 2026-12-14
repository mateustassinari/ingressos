package br.com.ingressos.fakepsp.application;

public class ChargeNotFoundException extends RuntimeException {

    public ChargeNotFoundException(String message) {
        super(message);
    }
}
