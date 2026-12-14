package br.com.ingressos.principal.checkout.api;

/** O meio de pagamento não respondeu a tempo ou respondeu com erro inesperado: tentar de novo depois. */
public class PaymentGatewayUnavailableException extends RuntimeException {

    public PaymentGatewayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public PaymentGatewayUnavailableException(String message) {
        super(message);
    }
}
