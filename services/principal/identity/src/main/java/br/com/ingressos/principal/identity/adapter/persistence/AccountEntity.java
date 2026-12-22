package br.com.ingressos.principal.identity.adapter.persistence;

import br.com.ingressos.principal.identity.adapter.security.CpfCipher.EncryptedCpf;
import br.com.ingressos.principal.identity.domain.Account;
import br.com.ingressos.principal.identity.domain.AccountId;
import br.com.ingressos.principal.identity.domain.Cpf;
import br.com.ingressos.principal.identity.domain.Email;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "account", schema = "identity")
class AccountEntity {

    @Id
    private UUID id;

    private String name;

    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "cpf_encrypted")
    private byte[] cpfEncrypted;

    @Column(name = "cpf_key_id")
    private String cpfKeyId;

    @Column(name = "cpf_lookup")
    private byte[] cpfLookup;

    @Column(name = "created_at")
    private Instant createdAt;

    protected AccountEntity() {
    }

    AccountEntity(Account account, EncryptedCpf cpf, byte[] cpfLookup) {
        this.id = account.id().value();
        this.name = account.name();
        this.email = account.email().value();
        this.passwordHash = account.passwordHash();
        this.cpfEncrypted = cpf.content();
        this.cpfKeyId = cpf.keyId();
        this.cpfLookup = cpfLookup;
        this.createdAt = account.createdAt();
    }

    AccountId accountId() {
        return new AccountId(id);
    }

    EncryptedCpf encryptedCpf() {
        return new EncryptedCpf(cpfEncrypted, cpfKeyId);
    }

    Account toDomain(Cpf cpf) {
        return new Account(accountId(), name, new Email(email), passwordHash, cpf, createdAt);
    }
}
