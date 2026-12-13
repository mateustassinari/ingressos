-- Eventos já processados por cada consumidor do Inventário (ADR 12). A entrega é "pelo menos uma
-- vez": a mesma mensagem pode chegar de novo, e esta tabela é o que faz a repetição ser ignorada.
CREATE TABLE processed_event (
    consumer     varchar(100) NOT NULL,
    event_id     uuid         NOT NULL,
    processed_at timestamptz  NOT NULL,
    PRIMARY KEY (consumer, event_id)
);
