-- Pista: vagas por quantidade, sem assento (ADR 2).

-- Vagas livres agora. Só a pista usa: no numerado, quem diz o que está livre é cada assento.
ALTER TABLE section ADD COLUMN available integer;
UPDATE section SET available = capacity WHERE mode = 'GENERAL_ADMISSION';
ALTER TABLE section ADD CONSTRAINT section_available_only_when_standing
    CHECK ((mode = 'GENERAL_ADMISSION') = (available IS NOT NULL));
-- A última barreira: mesmo com um erro no código, o banco recusa vender além da capacidade.
ALTER TABLE section ADD CONSTRAINT section_available_within_capacity CHECK (available BETWEEN 0 AND capacity);

-- Quantas vagas de pista foram pedidas; vazio na reserva de assentos.
ALTER TABLE hold ADD COLUMN requested_standing integer CHECK (requested_standing > 0);

-- As vagas de pista de cada reserva, juntas por preço: a que atravessa a virada do lote tem duas linhas.
CREATE TABLE hold_standing (
    hold_id     uuid    NOT NULL REFERENCES hold (id),
    price_cents bigint  NOT NULL CHECK (price_cents >= 0),
    quantity    integer NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (hold_id, price_cents)
);
