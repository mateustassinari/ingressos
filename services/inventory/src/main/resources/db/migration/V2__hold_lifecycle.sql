-- Ciclo de vida da reserva: liberação, expiração e Idempotency-Key.

-- Os assentos pedidos, e não só os obtidos: uma repetição com a mesma Idempotency-Key devolve
-- a mesma resposta, inclusive o "3 de 4" da reserva parcial. Formato: "F10,F11,F12".
ALTER TABLE hold ADD COLUMN requested_seats varchar(200) NOT NULL DEFAULT '';
ALTER TABLE hold ALTER COLUMN requested_seats DROP DEFAULT;

-- A expiração procura só as reservas ativas, da que vence primeiro para a última.
CREATE INDEX hold_active_expires_idx ON hold (expires_at) WHERE status = 'ACTIVE';

-- Uma linha por pedido de reserva com Idempotency-Key. A chave é do comprador: duas pessoas
-- podem gerar a mesma chave sem uma ver a reserva da outra.
CREATE TABLE idempotency_key (
    buyer_id    uuid         NOT NULL,
    key_value   varchar(100) NOT NULL,
    -- SHA-256 do pedido: a mesma chave com outro pedido é recusada.
    fingerprint char(64)     NOT NULL,
    hold_id     uuid         REFERENCES hold (id),
    created_at  timestamptz  NOT NULL,
    PRIMARY KEY (buyer_id, key_value)
);
