package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;

/**
 * Porta: a estratégia que segura os assentos. É aqui que mora a pergunta "como garantir que o mesmo
 * assento não vai para duas pessoas ao mesmo tempo". Cada estratégia é um adaptador; qual usar é
 * configuração, para que todas possam ser medidas lado a lado (ADR 4).
 *
 * <p>Devolver assentos (liberação e expiração) também fica aqui: quem segura é quem solta.
 */
public interface SeatReservations {

    /**
     * Tenta reter os assentos pedidos e grava a reserva com os que conseguiu.
     * Roda dentro da transação do caso de uso: se ninguém for obtido, o caso de uso desfaz tudo.
     */
    Outcome reserve(HoldId holdId, BuyerId buyer, SeatRequest request, Instant expiresAt);

    /**
     * Libera uma reserva ativa do comprador e devolve os assentos ao estoque.
     *
     * @return o resultado; {@link Release#NOT_FOUND} também quando a reserva é de outro comprador
     */
    Release release(HoldId holdId, BuyerId buyer);

    /**
     * Marca como expiradas até {@code limit} reservas ativas vencidas em {@code now} e devolve os assentos.
     * Reservas que outra transação está mexendo agora ficam para a próxima rodada.
     *
     * @return as reservas expiradas nesta chamada
     */
    List<HoldId> expireDue(Instant now, int limit);

    /** Os assentos obtidos e o preço do lote vigente do setor, travado na reserva. */
    record Outcome(List<SeatLabel> obtained, Money lockedPrice) {
    }

    enum Release {
        /** Estava ativa: agora está liberada, e os assentos voltaram ao estoque. */
        RELEASED,
        /** Já tinha sido liberada ou já tinha expirado: nada mudou. */
        ALREADY_ENDED,
        NOT_FOUND
    }
}
