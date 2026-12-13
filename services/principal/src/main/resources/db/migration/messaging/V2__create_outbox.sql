-- Outbox do principal (ADR 12): todos os módulos gravam aqui os eventos que publicam, na mesma
-- transação do dado. Um só publicador por serviço mantém a ordem simples.
--
-- O principal tem um só Flyway, com uma sequência de versões para todos os módulos: por isso V2,
-- depois do V1 do catálogo.

CREATE TABLE messaging.outbox (
    -- Ordem de gravação: é a ordem de publicação.
    position      bigserial    PRIMARY KEY,
    id            uuid         NOT NULL UNIQUE,
    topic         varchar(100) NOT NULL,
    message_key   varchar(100) NOT NULL,
    event_type    varchar(100) NOT NULL,
    event_version integer      NOT NULL,
    payload       text         NOT NULL,
    created_at    timestamptz  NOT NULL,
    published_at  timestamptz
);

-- O publicador procura só o que falta publicar.
CREATE INDEX outbox_unpublished_idx ON messaging.outbox (position) WHERE published_at IS NULL;
