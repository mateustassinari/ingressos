-- O último aviso à Fila de quantas vagas restam em cada sessão: diz se o número mudou e numera os avisos.
CREATE TABLE availability_notice (
    event_day_id uuid    PRIMARY KEY,
    -- Cresce a cada aviso: a Fila ignora um que chegue repetido ou atrasado.
    revision     bigint  NOT NULL,
    available    integer NOT NULL,
    may_return   integer NOT NULL
);
