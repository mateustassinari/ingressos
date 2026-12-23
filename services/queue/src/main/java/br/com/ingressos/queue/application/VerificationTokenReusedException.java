package br.com.ingressos.queue.application;

/** O token da verificação humana já foi usado em outra entrada. Cada um serve para uma só (ADR 7). */
public class VerificationTokenReusedException extends RuntimeException {

    public VerificationTokenReusedException() {
        super("Esta verificação já foi usada. Faça a verificação de novo.");
    }
}
