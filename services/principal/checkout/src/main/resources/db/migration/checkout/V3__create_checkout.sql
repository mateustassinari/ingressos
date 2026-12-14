-- Checkout: pedidos e o estado da saga do pagamento (ADR 3).
-- O principal tem um só Flyway, com uma sequência de versões para todos os módulos: por isso V3.
-- Nomes com o schema: o schema padrão do Flyway é o primeiro da lista (catalog).

CREATE TABLE checkout.orders (
    id               uuid         PRIMARY KEY,
    buyer_id         uuid         NOT NULL,
    hold_id          uuid         NOT NULL,
    idempotency_key  varchar(100) NOT NULL,
    status           varchar(30)  NOT NULL,
    -- Próximo passo da saga: se o principal cair, ela continua daqui.
    step             varchar(30)  NOT NULL,
    amount_cents     bigint,
    payment_id       varchar(100),
    attempts         integer      NOT NULL,
    next_attempt_at  timestamptz  NOT NULL,
    last_error       varchar(500),
    created_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL,
    -- Um pedido por reserva.
    CONSTRAINT orders_hold_unique UNIQUE (hold_id),
    -- A mesma Idempotency-Key do mesmo comprador é o mesmo pedido.
    CONSTRAINT orders_idempotency_unique UNIQUE (buyer_id, idempotency_key)
);

-- A retomada procura só os pedidos com um passo a fazer, pela hora da próxima tentativa.
CREATE INDEX orders_due_idx ON checkout.orders (next_attempt_at) WHERE step NOT IN ('AWAIT_RESULT', 'DONE');
