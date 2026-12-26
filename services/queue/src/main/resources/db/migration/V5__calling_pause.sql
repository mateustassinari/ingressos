-- A pausa da chamada quando o PSP cai (ADR 10). Uma linha só, para todas as salas: o PSP é o mesmo. Gravada no banco,
-- para uma Fila que reinicia continuar pausada.
CREATE TABLE calling_pause (
    id         smallint    PRIMARY KEY CHECK (id = 1),
    paused     boolean     NOT NULL,
    -- Quando a última pausa acabou: daí em diante, o ritmo sobe aos poucos.
    resumed_at timestamptz
);

INSERT INTO calling_pause (id, paused) VALUES (1, false);
