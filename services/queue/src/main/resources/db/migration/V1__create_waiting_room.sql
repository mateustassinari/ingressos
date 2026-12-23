-- Sala de espera: uma por sessão publicada, e uma posição por conta (ADR 6).

CREATE TABLE waiting_room (
    event_day_id  uuid        PRIMARY KEY,
    opens_at      timestamptz NOT NULL,
    sales_open_at timestamptz NOT NULL
);

CREATE TABLE queue_position (
    id              uuid        PRIMARY KEY,
    event_day_id    uuid        NOT NULL REFERENCES waiting_room,
    account_id      uuid        NOT NULL,
    -- A ordem de chegada, dada pelo banco. É uma sequência só para todas as salas e tem buracos: serve para
    -- comparar quem chegou antes, não para contar pessoas.
    number          bigint      GENERATED ALWAYS AS IDENTITY UNIQUE,
    status          varchar(20) NOT NULL,
    -- Desde quando uma verificação humana está em andamento; nulo quando falta a pessoa mandar uma.
    verifying_since timestamptz,
    arrived_at      timestamptz NOT NULL
);

-- Uma posição por conta por sala. A descartada não conta: quem foi recusado pode voltar, no fim da fila.
CREATE UNIQUE INDEX queue_position_one_per_account_idx ON queue_position (event_day_id, account_id)
    WHERE status <> 'DROPPED';

-- Conta quem está à frente, só entre as posições válidas.
CREATE INDEX queue_position_valid_order_idx ON queue_position (event_day_id, number) WHERE status <> 'DROPPED';

-- A posição mais recente da conta, mesmo descartada.
CREATE INDEX queue_position_account_idx ON queue_position (event_day_id, account_id, number DESC);

-- Tokens de verificação humana já usados, enquanto o fornecedor ainda os aceitaria (ADR 7). Só o hash.
CREATE TABLE used_verification_token (
    token_hash bytea       PRIMARY KEY,
    expires_at timestamptz NOT NULL
);

CREATE INDEX used_verification_token_expires_idx ON used_verification_token (expires_at);
