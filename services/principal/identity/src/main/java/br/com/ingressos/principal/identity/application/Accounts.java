package br.com.ingressos.principal.identity.application;

import br.com.ingressos.principal.identity.domain.Account;
import br.com.ingressos.principal.identity.domain.AccountId;
import br.com.ingressos.principal.identity.domain.Cpf;
import br.com.ingressos.principal.identity.domain.Email;
import java.util.Optional;

/** Porta: onde as contas ficam guardadas. */
public interface Accounts {

    /**
     * Grava uma conta nova.
     *
     * @throws AccountAlreadyExistsException se o CPF ou o e-mail já tem conta, mesmo com dois cadastros simultâneos
     */
    void add(Account account);

    boolean exists(Cpf cpf);

    boolean exists(Email email);

    Optional<Account> find(AccountId id);

    Optional<Account> find(Email email);
}
