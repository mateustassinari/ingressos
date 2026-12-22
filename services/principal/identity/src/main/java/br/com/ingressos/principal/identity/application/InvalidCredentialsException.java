package br.com.ingressos.principal.identity.application;

/** E-mail ou senha errados. Não diz qual dos dois, para não revelar quem tem conta. */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("E-mail ou senha incorretos.");
    }
}
