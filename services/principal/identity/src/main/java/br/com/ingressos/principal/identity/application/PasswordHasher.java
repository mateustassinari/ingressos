package br.com.ingressos.principal.identity.application;

import br.com.ingressos.principal.identity.domain.Password;

/** Porta: transforma a senha em hash e confere uma tentativa. */
public interface PasswordHasher {

    String hash(Password password);

    boolean matches(String attempt, String hash);
}
