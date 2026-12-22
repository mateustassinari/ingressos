package br.com.ingressos.principal.identity.adapter.persistence;

import br.com.ingressos.principal.identity.adapter.security.CpfCipher;
import br.com.ingressos.principal.identity.application.AccountAlreadyExistsException;
import br.com.ingressos.principal.identity.application.Accounts;
import br.com.ingressos.principal.identity.domain.Account;
import br.com.ingressos.principal.identity.domain.AccountId;
import br.com.ingressos.principal.identity.domain.Cpf;
import br.com.ingressos.principal.identity.domain.Email;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
class JpaAccounts implements Accounts {

    private final AccountJpaRepository jpa;
    private final CpfCipher cipher;

    JpaAccounts(AccountJpaRepository jpa, CpfCipher cipher) {
        this.jpa = jpa;
        this.cipher = cipher;
    }

    @Override
    public void add(Account account) {
        try {
            jpa.saveAndFlush(new AccountEntity(account, cipher.encrypt(account.cpf(), account.id()),
                    cipher.lookupCode(account.cpf())));
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                String constraint = violation.getConstraintName();
                if (constraint.contains("account_cpf_unique")) {
                    throw AccountAlreadyExistsException.forCpf();
                }
                if (constraint.contains("account_email_unique")) {
                    throw AccountAlreadyExistsException.forEmail();
                }
            }
            throw e;
        }
    }

    @Override
    public boolean exists(Cpf cpf) {
        return jpa.existsByCpfLookup(cipher.lookupCode(cpf));
    }

    @Override
    public boolean exists(Email email) {
        return jpa.existsByEmail(email.value());
    }

    @Override
    public Optional<Account> find(AccountId id) {
        return jpa.findById(id.value()).map(this::toDomain);
    }

    @Override
    public Optional<Account> find(Email email) {
        return jpa.findByEmail(email.value()).map(this::toDomain);
    }

    private Account toDomain(AccountEntity entity) {
        return entity.toDomain(cipher.decrypt(entity.encryptedCpf(), entity.accountId()));
    }
}
