package br.com.ingressos.principal.payment.application;

import org.jspecify.annotations.Nullable;

/** O PSP não respondeu a tempo ou respondeu com erro inesperado. */
public class PspUnavailableException extends RuntimeException {

    public PspUnavailableException(String message, @Nullable Throwable cause) {
        super(message, cause);
    }
}
