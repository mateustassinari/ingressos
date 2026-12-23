package br.com.ingressos.queue.application;

import org.jspecify.annotations.Nullable;

/** O fornecedor da verificação humana está fora do ar ou demorou demais. A pessoa mantém o lugar. */
public class HumanVerificationUnavailableException extends RuntimeException {

    public HumanVerificationUnavailableException(String message, @Nullable Throwable cause) {
        super(message, cause);
    }
}
