-- Quantas vagas cada sessão ainda tem, avisado pelo Inventário. Sem linha, a Fila ainda não sabe e chama como sempre.
-- Sem chave estrangeira: o primeiro aviso pode chegar antes da publicação da sessão, que vem por outro tópico.
CREATE TABLE availability (
    event_day_id uuid    PRIMARY KEY,
    -- Número do aviso: um repetido ou atrasado é ignorado.
    revision     bigint  NOT NULL,
    available    integer NOT NULL,
    may_return   integer NOT NULL
);
