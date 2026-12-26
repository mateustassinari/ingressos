-- Se o PSP está fora do ar (ADR 10). Uma linha só, dividida por todas as instâncias do principal: quem reinicia no
-- meio de uma queda sabe que ela existe e continua testando a volta.
CREATE TABLE payment.psp_health (
    id         smallint    PRIMARY KEY CHECK (id = 1),
    available  boolean     NOT NULL,
    changed_at timestamptz NOT NULL
);

INSERT INTO payment.psp_health (id, available, changed_at) VALUES (1, true, now());
