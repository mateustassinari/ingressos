package br.com.ingressos.principal.identity.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Instant;

/** Conta verificada: existe uma por CPF. A senha fica só como hash. */
public record Account(AccountId id, String name, Email email, String passwordHash, Cpf cpf, Instant createdAt) {

    private static final int MAX_NAME = 120;

    public Account {
        name = name.strip();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw new DomainRuleViolation("O nome precisa ter de 1 a " + MAX_NAME + " caracteres.");
        }
    }

    /** Sem o hash da senha, que não deve parar num log. */
    @Override
    public String toString() {
        return "Account[" + id.value() + "]";
    }
}
