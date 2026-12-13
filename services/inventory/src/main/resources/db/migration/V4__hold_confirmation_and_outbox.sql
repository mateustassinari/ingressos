-- Confirmação da reserva pelo Checkout (ADR 3) e outbox do Inventário (ADR 12).

-- AWAITING_CONFIRMATION tem 21 caracteres; a coluna aceitava 20.
ALTER TABLE hold ALTER COLUMN status TYPE varchar(30);

-- A expiração passa a olhar também as reservas aguardando confirmação, que vencem no prazo longo.
DROP INDEX hold_active_expires_idx;
CREATE INDEX hold_open_expires_idx ON hold (expires_at) WHERE status IN ('ACTIVE', 'AWAITING_CONFIRMATION');

-- Eventos do Inventário, gravados na mesma transação da mudança e publicados depois.
CREATE TABLE outbox (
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
CREATE INDEX outbox_unpublished_idx ON outbox (position) WHERE published_at IS NULL;
