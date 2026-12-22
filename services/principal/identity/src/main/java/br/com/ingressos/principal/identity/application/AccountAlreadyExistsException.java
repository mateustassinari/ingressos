package br.com.ingressos.principal.identity.application;

/** O CPF ou o e-mail já tem conta. A mensagem não diz qual é a conta. */
public class AccountAlreadyExistsException extends RuntimeException {

    private AccountAlreadyExistsException(String message) {
        super(message);
    }

    public static AccountAlreadyExistsException forCpf() {
        return new AccountAlreadyExistsException("Já existe uma conta com este CPF.");
    }

    public static AccountAlreadyExistsException forEmail() {
        return new AccountAlreadyExistsException("Já existe uma conta com este e-mail.");
    }
}
