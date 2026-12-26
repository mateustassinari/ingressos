package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import br.com.ingressos.queue.domain.QueuePosition;
import java.time.Instant;
import java.util.Optional;

/** Porta: as posições da fila e os tokens de verificação já usados. */
public interface QueuePositions {

    /**
     * Dá um lugar no fim da fila, com uma verificação em andamento desde {@code now}.
     *
     * @return vazio se a conta já tem um lugar válido nesta sala
     */
    Optional<QueuePosition> append(EventDayId eventDayId, AccountId accountId, Instant now);

    /** Encerra a posição de quem confirmou presença e já passou do prazo para reservar; a conta pode entrar de novo. */
    void closeTimeOver(EventDayId eventDayId, AccountId accountId, Instant now);

    /** A posição mais recente da conta nesta sala, mesmo que descartada. */
    Optional<QueuePosition> findLatest(EventDayId eventDayId, AccountId accountId);

    /** Quantas pessoas ainda não chamadas estão antes desta na fila. */
    long countAhead(QueuePosition position);

    /**
     * Começa outra verificação, se a posição ainda está pendente e nenhuma está em andamento.
     *
     * @param abandonedBefore uma verificação começada antes disso é dada como perdida
     * @return false se outro pedido chegou antes
     */
    boolean startVerification(PositionId id, Instant now, Instant abandonedBefore);

    /**
     * Grava o resultado da verificação começada em {@code startedAt}. O de uma verificação que já foi trocada
     * por outra não muda nada.
     */
    void finishVerification(PositionId id, Instant startedAt, boolean human);

    /** O fornecedor não respondeu: a posição continua pendente, à espera de outro token. */
    void cancelVerification(PositionId id, Instant startedAt);

    /**
     * Marca o token como usado.
     *
     * @return false se ele já tinha sido usado
     */
    boolean useToken(byte[] tokenHash, Instant expiresAt);

    int deleteTokensExpiredBefore(Instant now);
}
