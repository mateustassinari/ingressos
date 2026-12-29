-- Meta da compra (ADR 16): o pedido que passou do prazo sem resultado é contado uma vez só, mesmo com o principal
-- reiniciando ou com duas instâncias.
ALTER TABLE checkout.orders ADD COLUMN late boolean NOT NULL DEFAULT false;

-- A cada 10 segundos, só os pedidos ainda sem resultado são lidos.
CREATE INDEX orders_open_idx ON checkout.orders (created_at) WHERE status IN ('CREATED', 'AWAITING_PAYMENT');
