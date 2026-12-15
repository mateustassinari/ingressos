package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.PriceLadder;
import br.com.ingressos.inventory.domain.PricedSeat;
import br.com.ingressos.inventory.domain.SeatRequest;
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
     * Marca como expiradas até {@code limit} reservas vencidas em {@code now} (ativas no prazo normal,
     * ou aguardando confirmação no prazo longo) e devolve os assentos. Reservas que outra transação
     * está mexendo agora ficam para a próxima rodada.
     *
     * @return as reservas expiradas nesta chamada
     */
    List<EndedHold> expireDue(Instant now, int limit);

    /**
     * Passa de ativa para aguardando confirmação, com o prazo longo, se ainda estiver ativa e no prazo.
     *
     * @return true se mudou; false se outra transação mudou antes ou o prazo normal já passou
     */
    boolean startConfirmation(HoldId holdId, Instant now, Instant deadline);

    /**
     * Passa de aguardando confirmação para confirmada e vende os assentos, se ainda estiver no prazo longo.
     *
     * @return true se mudou; false se outra transação mudou antes ou o prazo longo já passou
     */
    boolean confirm(HoldId holdId, Instant now);

    /**
     * Libera, a pedido do Checkout, uma reserva ativa ou aguardando confirmação, e devolve os assentos.
     *
     * @return true se mudou; false se outra transação mudou antes (confirmou, expirou ou liberou)
     */
    boolean releaseForCheckout(HoldId holdId);

    /**
     * Os assentos obtidos, cada um com o preço do lote em que foi pego, e as viradas de lote que a
     * reserva causou (a que pegou a última vaga de um lote faz o próximo valer).
     */
    record Outcome(List<PricedSeat> seats, List<PriceLadder.Advance> advances) {

        public Outcome {
            seats = List.copyOf(seats);
            advances = List.copyOf(advances);
        }
    }

    /** Uma reserva que terminou, com a sessão dela (a chave do evento). */
    record EndedHold(HoldId holdId, EventDayId eventDayId) {
    }

    enum Release {
        /** Estava ativa: agora está liberada, e os assentos voltaram ao estoque. */
        RELEASED,
        /** Já tinha sido liberada ou já tinha expirado: nada mudou. */
        ALREADY_ENDED,
        /** O pagamento está em andamento ou já foi confirmado: o comprador não libera por aqui. */
        IN_CHECKOUT,
        NOT_FOUND
    }
}
