-- O rastro de quem gravou o evento, para o envio e quem o ler continuarem a mesma linha do tempo (ADR 15).
-- Vazio nos eventos antigos e quando não havia rastro.
ALTER TABLE messaging.outbox ADD COLUMN trace_parent varchar(55);
