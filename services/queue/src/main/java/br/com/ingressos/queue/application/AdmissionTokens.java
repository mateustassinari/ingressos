package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import java.time.Instant;

/** Porta: assina o token da fila, com que a pessoa reserva no Inventário (ADR 14). */
public interface AdmissionTokens {

    /** Pedir de novo para a mesma posição dá outro token com o mesmo prazo: recarregar a página não ganha tempo. */
    String issue(PositionId positionId, EventDayId eventDayId, AccountId accountId, Instant issuedAt,
            Instant expiresAt);
}
