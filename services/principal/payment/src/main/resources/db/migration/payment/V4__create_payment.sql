-- Pagamento: as cobranças feitas no PSP e os webhooks já tratados.
-- O principal tem um só Flyway, com uma sequência de versões para todos os módulos: por isso V4.
-- Nomes com o schema: o schema padrão do Flyway é o primeiro da lista (catalog).

-- Liga o id da cobrança no PSP ao pedido: é assim que um webhook encontra o pedido dele.
CREATE TABLE payment.psp_payment (
    payment_id   varchar(100) PRIMARY KEY,
    order_id     uuid         NOT NULL,
    amount_cents bigint       NOT NULL,
    status       varchar(20)  NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL
);

-- A consulta de segurança procura só as cobranças ainda pendentes.
CREATE INDEX psp_payment_pending_idx ON payment.psp_payment (created_at) WHERE status = 'PENDING';

-- Webhooks já tratados, para ignorar o mesmo aviso recebido de novo.
CREATE TABLE payment.processed_event (
    consumer     varchar(100) NOT NULL,
    event_id     uuid         NOT NULL,
    processed_at timestamptz  NOT NULL,
    PRIMARY KEY (consumer, event_id)
);
