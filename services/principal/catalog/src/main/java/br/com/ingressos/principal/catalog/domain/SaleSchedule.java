package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Instant;

/** Quando a sala de espera abre e quando a venda começa. A sala abre antes, para a fila se formar. */
public record SaleSchedule(Instant waitingRoomOpensAt, Instant salesOpenAt) {

    public SaleSchedule {
        if (!waitingRoomOpensAt.isBefore(salesOpenAt)) {
            throw new DomainRuleViolation("A sala de espera precisa abrir antes da venda");
        }
    }
}
