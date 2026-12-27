package br.com.ingressos.queue.application;

/**
 * O token perdeu a validade antes de ser conferido. Isso não diz nada sobre a pessoa: ela mantém o lugar, e a página
 * manda outro.
 */
public class VerificationTokenExpiredException extends RuntimeException {

    public VerificationTokenExpiredException() {
        super("O token da verificação humana venceu antes de ser conferido");
    }
}
