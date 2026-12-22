-- Identidade: contas com CPF verificado (ADR 8).
-- O principal tem um só Flyway, com uma sequência de versões para todos os módulos: por isso V6.

CREATE TABLE identity.account (
    id             uuid         PRIMARY KEY,
    name           varchar(120) NOT NULL,
    -- Sempre em minúsculas.
    email          varchar(254) NOT NULL,
    password_hash  varchar(100) NOT NULL,
    -- CPF cifrado, e qual chave o cifrou. O mesmo CPF gera textos diferentes: não serve para comparar.
    cpf_encrypted  bytea        NOT NULL,
    cpf_key_id     varchar(40)  NOT NULL,
    -- Código calculado do CPF com outra chave: sempre igual para o mesmo CPF.
    cpf_lookup     bytea        NOT NULL,
    created_at     timestamptz  NOT NULL,
    CONSTRAINT account_email_unique UNIQUE (email),
    -- Uma conta por CPF, mesmo com dois cadastros simultâneos.
    CONSTRAINT account_cpf_unique UNIQUE (cpf_lookup)
);
