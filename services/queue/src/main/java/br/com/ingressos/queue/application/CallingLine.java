package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import br.com.ingressos.queue.domain.QueuePosition;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Porta: a fila vista por quem chama. Tudo aqui roda dentro de uma transação. */
public interface CallingLine {

    /** As sessões com a venda aberta, alguém esperando e, até onde se sabe, vaga livre. */
    List<EventDayId> withPeopleToCall(Instant now);

    /** O ritmo já gasto de uma sala, nulo antes da primeira chamada. */
    record Spent(@Nullable Instant until) {
    }

    /**
     * Reserva a vez de chamar nesta sala até o fim da transação.
     *
     * @return vazio se outra instância da Fila está chamando agora
     */
    Optional<Spent> lock(EventDayId eventDayId);

    void spend(EventDayId eventDayId, Instant until);

    /** Chama as próximas pessoas verificadas, na ordem da fila. */
    List<QueuePosition> callNext(EventDayId eventDayId, int people, Instant confirmBy);

    /** Quantas pessoas foram chamadas e ainda não confirmaram. */
    int countCalled(EventDayId eventDayId);

    /** Quantas pessoas esperam na fila, contando no máximo até {@code atMost}. */
    long countInLine(EventDayId eventDayId, long atMost);

    /**
     * Libera com "esgotado" até {@code limit} pessoas que estão depois das {@code kept} primeiras da fila.
     *
     * @return quantas foram liberadas
     */
    int dropSoldOutAfter(EventDayId eventDayId, long kept, int limit);

    /** Chamadas com o prazo vencido, travadas até o fim da transação. */
    List<QueuePosition> lockExpiredCalls(Instant now, int limit);

    /**
     * Dá um prazo novo a todos os que foram chamados e ainda não confirmaram.
     *
     * @return quantas pessoas ganharam prazo
     */
    int renewCalls(Instant confirmBy);

    /** O lugar logo depois da pessoa {@code people} da fila, ou depois da última, se houver menos gente. */
    long placeAfter(EventDayId eventDayId, int people);

    void requeue(PositionId id, long place);

    void drop(PositionId id);

    /**
     * Confirma a presença, se o prazo ainda não venceu.
     *
     * @param until até quando a pessoa pode reservar
     * @return false se a posição não estava chamada ou o prazo passou
     */
    boolean admit(PositionId id, Instant now, Instant until);
}
