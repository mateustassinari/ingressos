package br.com.ingressos.queue.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Instant;

/** Sala de espera de uma sessão. Abre antes da venda, para a fila se formar. */
public record WaitingRoom(EventDayId eventDayId, Instant opensAt, Instant salesOpenAt) {

    public WaitingRoom {
        if (!opensAt.isBefore(salesOpenAt)) {
            throw new DomainRuleViolation("A sala de espera precisa abrir antes da venda");
        }
    }

    /** No instante exato da abertura, a sala já está aberta. */
    public boolean isOpen(Instant now) {
        return !now.isBefore(opensAt);
    }
}
