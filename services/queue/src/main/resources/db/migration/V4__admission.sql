-- O prazo de quem confirmou presença: depois dele, a pessoa pode entrar de novo, no fim da fila (ADR 14).

ALTER TABLE queue_position
    -- Até quando vale o token da fila; preenchido na confirmação de presença.
    ADD COLUMN admitted_until timestamptz;

-- Quem confirmou antes de o token existir não tem com o que comprar: o prazo já nasce vencido.
UPDATE queue_position SET admitted_until = arrived_at WHERE status = 'ADMITTED';
