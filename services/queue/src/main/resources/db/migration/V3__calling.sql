-- Chamada para comprar, prazo de presença e segunda chance (ADR 6).

ALTER TABLE waiting_room
    -- Até quando o ritmo da chamada já foi gasto; nulo antes da primeira.
    ADD COLUMN last_call_at timestamptz;

ALTER TABLE queue_position
    -- Lugar de quem voltou para trás na segunda chance; nulo para quem segue na ordem de chegada.
    ADD COLUMN moved_to         bigint,
    ADD COLUMN last_chance      boolean     NOT NULL DEFAULT false,
    ADD COLUMN confirm_by       timestamptz,
    ADD COLUMN drop_reason      varchar(20);

UPDATE queue_position SET drop_reason = 'NOT_HUMAN' WHERE status = 'DROPPED';

-- Quem ainda não foi chamado, na ordem da fila: serve para contar quem está à frente e achar os próximos.
DROP INDEX queue_position_valid_order_idx;
CREATE INDEX queue_position_line_idx ON queue_position (event_day_id, (coalesce(moved_to, number)), number)
    WHERE status IN ('PENDING', 'WAITING');

-- As chamadas que venceram.
CREATE INDEX queue_position_confirm_by_idx ON queue_position (confirm_by) WHERE status = 'CALLED';
