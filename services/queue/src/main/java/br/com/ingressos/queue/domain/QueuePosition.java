package br.com.ingressos.queue.domain;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * O lugar de uma conta na fila de uma sessão.
 *
 * @param number a ordem de chegada; serve para comparar, e não para contar pessoas
 * @param movedTo o lugar de quem foi para trás na segunda chance; nulo para quem segue na ordem de chegada
 * @param verifyingSince desde quando há uma verificação humana em andamento
 * @param lastChance já faltou a uma chamada; se faltar de novo, perde o lugar
 * @param confirmBy até quando confirmar presença, para quem foi chamado
 * @param admittedUntil até quando reservar, para quem confirmou
 */
public record QueuePosition(PositionId id, EventDayId eventDayId, AccountId accountId, long number,
        @Nullable Long movedTo, PositionStatus status, @Nullable Instant verifyingSince, Instant arrivedAt,
        boolean lastChance, @Nullable Instant confirmBy, @Nullable Instant admittedUntil,
        @Nullable DropReason dropReason) {

    /**
     * A posição como vale agora. O prazo de quem confirmou acaba sozinho, sem ninguém gravar nada no banco: a partir
     * dele, a posição conta como perdida.
     */
    public QueuePosition asOf(Instant now) {
        if (status != PositionStatus.ADMITTED || (admittedUntil != null && now.isBefore(admittedUntil))) {
            return this;
        }
        return new QueuePosition(id, eventDayId, accountId, number, movedTo, PositionStatus.DROPPED, verifyingSince,
                arrivedAt, lastChance, confirmBy, admittedUntil, DropReason.TIME_OVER);
    }

    /** O lugar na ordem da fila. Num empate, quem chegou antes (menor número) vai na frente. */
    public long place() {
        return movedTo == null ? number : movedTo;
    }

    /** Ainda não foi chamada: conta como alguém à frente de quem vem depois. */
    public boolean isInLine() {
        return status == PositionStatus.PENDING || status == PositionStatus.WAITING;
    }

    /**
     * Diz se falta a pessoa mandar uma verificação: nenhuma em andamento, ou uma que ficou sem resposta por
     * tempo demais.
     */
    public boolean needsVerification(Instant now, Duration abandonedAfter) {
        return status == PositionStatus.PENDING
                && (verifyingSince == null || verifyingSince.plus(abandonedAfter).isBefore(now));
    }

    /** No instante exato do prazo ainda dá tempo. */
    public boolean canConfirm(Instant now) {
        return status == PositionStatus.CALLED && confirmBy != null && !now.isAfter(confirmBy);
    }
}
