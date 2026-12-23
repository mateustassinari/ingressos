-- Eventos do catálogo já processados: a mesma mensagem pode chegar de novo (ADR 12).
CREATE TABLE processed_event (
    consumer     varchar(100) NOT NULL,
    event_id     uuid         NOT NULL,
    processed_at timestamptz  NOT NULL,
    PRIMARY KEY (consumer, event_id)
);

-- Eventos da Fila, gravados na mesma transação da posição e publicados depois.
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

CREATE INDEX outbox_unpublished_idx ON outbox (position) WHERE published_at IS NULL;
