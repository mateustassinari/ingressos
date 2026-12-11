-- Estoque de cada sessão publicada e as reservas sobre ele.
-- Montado a partir do snapshot da sessão (setores, mapa e lotes); o catálogo não é consultado.

CREATE TABLE section (
    event_day_id uuid         NOT NULL,
    name         varchar(100) NOT NULL,
    mode         varchar(20)  NOT NULL,
    capacity     integer      NOT NULL CHECK (capacity > 0),
    -- Índice do lote cujo preço vale agora. O preço só sobe: este número nunca diminui.
    current_tier integer      NOT NULL DEFAULT 0,
    PRIMARY KEY (event_day_id, name)
);

CREATE TABLE price_tier (
    event_day_id    uuid         NOT NULL,
    section         varchar(100) NOT NULL,
    position        integer      NOT NULL,
    name            varchar(100) NOT NULL,
    price_cents     bigint       NOT NULL CHECK (price_cents >= 0),
    max_quantity    integer,
    available_until timestamptz,
    PRIMARY KEY (event_day_id, section, position),
    FOREIGN KEY (event_day_id, section) REFERENCES section (event_day_id, name)
);

CREATE TABLE seat (
    id           uuid         PRIMARY KEY,
    event_day_id uuid         NOT NULL,
    section      varchar(100) NOT NULL,
    row_label    varchar(10)  NOT NULL,
    number       integer      NOT NULL,
    status       varchar(10)  NOT NULL,
    FOREIGN KEY (event_day_id, section) REFERENCES section (event_day_id, name),
    UNIQUE (event_day_id, section, row_label, number)
);

CREATE TABLE hold (
    id                 uuid         PRIMARY KEY,
    event_day_id       uuid         NOT NULL,
    section            varchar(100) NOT NULL,
    buyer_id           uuid         NOT NULL,
    locked_price_cents bigint       NOT NULL,
    expires_at         timestamptz  NOT NULL,
    status             varchar(20)  NOT NULL,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    FOREIGN KEY (event_day_id, section) REFERENCES section (event_day_id, name)
);

-- Que assentos cada reserva segura. De propósito, nada aqui impede o mesmo assento em duas reservas
-- ativas: é a proteção que a estratégia ingênua não tem e que as estratégias corretas vão trazer.
CREATE TABLE hold_seat (
    hold_id uuid NOT NULL REFERENCES hold (id),
    seat_id uuid NOT NULL REFERENCES seat (id),
    PRIMARY KEY (hold_id, seat_id)
);

CREATE INDEX hold_seat_seat_idx ON hold_seat (seat_id);
