-- Catálogo: eventos, sessões, setores, lotes e fileiras do mapa.
-- Cada módulo do principal tem o próprio schema; nenhum outro módulo lê estas tabelas.

CREATE TABLE event (
    id               uuid         PRIMARY KEY,
    organization_id  uuid         NOT NULL,
    name             varchar(200) NOT NULL,
    status           varchar(20)  NOT NULL,
    rejection_reason varchar(500),
    version          bigint       NOT NULL
);

CREATE INDEX event_organization_idx ON event (organization_id);

CREATE TABLE event_day (
    id                    uuid        PRIMARY KEY,
    event_id              uuid        NOT NULL REFERENCES event (id),
    starts_at             timestamptz NOT NULL,
    status                varchar(20) NOT NULL,
    waiting_room_opens_at timestamptz,
    sales_open_at         timestamptz,
    version               bigint      NOT NULL,
    -- A agenda de venda existe só depois de publicar.
    CONSTRAINT event_day_schedule_when_published CHECK (
        (status = 'PUBLISHED') = (waiting_room_opens_at IS NOT NULL AND sales_open_at IS NOT NULL)
    )
);

CREATE INDEX event_day_event_idx ON event_day (event_id);

CREATE TABLE section (
    id           bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_day_id uuid         NOT NULL REFERENCES event_day (id) ON DELETE CASCADE,
    position     integer      NOT NULL,
    name         varchar(100) NOT NULL,
    mode         varchar(20)  NOT NULL,
    capacity     integer      NOT NULL CHECK (capacity > 0)
);

-- Nome do setor único na sessão, sem diferenciar maiúsculas (a mesma regra do domínio).
CREATE UNIQUE INDEX section_name_per_event_day_idx ON section (event_day_id, lower(name));

CREATE TABLE section_price_tier (
    section_id      bigint       NOT NULL REFERENCES section (id) ON DELETE CASCADE,
    position        integer      NOT NULL,
    name            varchar(100) NOT NULL,
    price_cents     bigint       NOT NULL CHECK (price_cents >= 0),
    max_quantity    integer      CHECK (max_quantity > 0),
    available_until timestamptz,
    PRIMARY KEY (section_id, position)
);

CREATE TABLE section_seat_row (
    section_id bigint      NOT NULL REFERENCES section (id) ON DELETE CASCADE,
    position   integer     NOT NULL,
    label      varchar(10) NOT NULL,
    seats      integer     NOT NULL CHECK (seats > 0),
    PRIMARY KEY (section_id, position)
);
