package br.com.ingressos.queue.domain;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * O lugar de uma conta na fila de uma sessão.
 *
 * @param number a ordem de chegada; serve para comparar, e não para contar pessoas
 * @param verifyingSince desde quando há uma verificação humana em andamento
 */
public record QueuePosition(PositionId id, EventDayId eventDayId, AccountId accountId, long number,
        PositionStatus status, @Nullable Instant verifyingSince, Instant arrivedAt) {

    /**
     * Diz se falta a pessoa mandar uma verificação: nenhuma em andamento, ou uma que ficou sem resposta por
     * tempo demais.
     */
    public boolean needsVerification(Instant now, Duration abandonedAfter) {
        return status == PositionStatus.PENDING
                && (verifyingSince == null || verifyingSince.plus(abandonedAfter).isBefore(now));
    }
}
