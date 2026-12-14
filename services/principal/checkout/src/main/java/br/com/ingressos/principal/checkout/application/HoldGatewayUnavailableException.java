package br.com.ingressos.principal.checkout.application;

/** O Inventário não respondeu a tempo ou respondeu com erro inesperado: tentar de novo depois. */
public class HoldGatewayUnavailableException extends RuntimeException {

    public HoldGatewayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public HoldGatewayUnavailableException(String message) {
        super(message);
    }
}
