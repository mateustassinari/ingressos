-- Virada exata do lote no setor numerado, com preço por assento.
--
-- taken_in_tier: quantas vagas o lote vigente já entregou. Só aumenta: uma reserva que vence ou é
-- liberada devolve o assento ao setor, mas não devolve a vaga ao lote. Por isso o lote nunca volta.
ALTER TABLE section ADD COLUMN taken_in_tier integer NOT NULL DEFAULT 0 CHECK (taken_in_tier >= 0);

-- O preço passa a ser de cada assento, não da reserva: a reserva que atravessa a virada paga cada
-- assento pelo lote dele. As reservas que já existem levam o preço que tinham para cada assento.
ALTER TABLE hold_seat ADD COLUMN price_cents bigint;
UPDATE hold_seat hs SET price_cents = h.locked_price_cents FROM hold h WHERE h.id = hs.hold_id;
ALTER TABLE hold_seat ALTER COLUMN price_cents SET NOT NULL;
ALTER TABLE hold_seat ADD CONSTRAINT hold_seat_price_not_negative CHECK (price_cents >= 0);
ALTER TABLE hold DROP COLUMN locked_price_cents;
