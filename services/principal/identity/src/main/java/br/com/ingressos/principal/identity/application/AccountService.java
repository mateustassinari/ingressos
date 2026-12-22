package br.com.ingressos.principal.identity.application;

import br.com.ingressos.principal.identity.application.AccessTokens.AccessToken;
import br.com.ingressos.principal.identity.domain.Account;
import br.com.ingressos.principal.identity.domain.AccountId;
import br.com.ingressos.principal.identity.domain.Cpf;
import br.com.ingressos.principal.identity.domain.Email;
import br.com.ingressos.principal.identity.domain.Password;
import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Cadastro com CPF verificado e login (ADR 8). */
@Service
public class AccountService {

    private final Accounts accounts;
    private final CpfVerification verification;
    private final PasswordHasher passwords;
    private final AccessTokens tokens;
    private final Clock clock;
    /** Hash de uma senha que ninguém tem: conferido quando o e-mail não existe. */
    private final String decoyHash;

    public AccountService(Accounts accounts, CpfVerification verification, PasswordHasher passwords,
            AccessTokens tokens, Clock clock) {
        this.accounts = accounts;
        this.verification = verification;
        this.passwords = passwords;
        this.tokens = tokens;
        this.clock = clock;
        this.decoyHash = passwords.hash(new Password("A!" + UUID.randomUUID()));
    }

    /**
     * Cria a conta. Sem {@code @Transactional}: a chamada ao fornecedor pode demorar e não deve prender uma
     * conexão do banco. As consultas antes dela só poupam a chamada; quem garante uma conta por CPF é o
     * índice único, ao gravar.
     */
    public Account register(String name, Email email, Password password, Cpf cpf) {
        if (accounts.exists(cpf)) {
            throw AccountAlreadyExistsException.forCpf();
        }
        if (accounts.exists(email)) {
            throw AccountAlreadyExistsException.forEmail();
        }
        if (!verification.isRegular(cpf)) {
            throw new DomainRuleViolation("O CPF não foi aprovado na verificação.");
        }
        // O Postgres guarda microssegundos: cortar aqui deixa o cadastro e a consulta iguais.
        Instant createdAt = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        var account = new Account(AccountId.random(), name, email, passwords.hash(password), cpf, createdAt);
        accounts.add(account);
        return account;
    }

    /**
     * Confere e-mail e senha e devolve o token. Com um e-mail sem conta, confere a senha contra um hash
     * qualquer: sem isso, a resposta mais rápida revelaria quem tem conta.
     */
    public AccessToken login(String email, String password) {
        Optional<Account> account = findByEmail(email);
        boolean matches = passwords.matches(password, account.map(Account::passwordHash).orElse(decoyHash));
        if (account.isEmpty() || !matches) {
            throw new InvalidCredentialsException();
        }
        return tokens.issue(account.get().id());
    }

    public Account find(AccountId id) {
        return accounts.find(id).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
    }

    /** Um texto que nem é e-mail recebe a mesma resposta de um e-mail sem conta. */
    private Optional<Account> findByEmail(String email) {
        try {
            return accounts.find(new Email(email));
        } catch (DomainRuleViolation e) {
            return Optional.empty();
        }
    }
}
