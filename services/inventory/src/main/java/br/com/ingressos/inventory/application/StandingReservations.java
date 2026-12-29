package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.PriceLadder;
import br.com.ingressos.inventory.domain.StandingRequest;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;

/**
 * Porta: segura vagas de pista sem passar da capacidade do setor. Separada de {@link SeatReservations} porque a disputa
 * é outra: lá, cada assento; aqui, um número só por setor. Devolver as vagas é igual para as duas e fica lá.
 */
public interface StandingReservations {

    /**
     * Segura as vagas que houver, até a quantidade pedida, e grava a reserva. Roda dentro da transação do caso de uso:
     * se não houver nenhuma, o caso de uso desfaz tudo.
     */
    Outcome reserve(HoldId holdId, BuyerId buyer, StandingRequest request, Instant expiresAt);

    /** O preço de cada vaga obtida, pelo lote em que ela foi pega, e as viradas de lote que a reserva causou. */
    record Outcome(List<Money> prices, List<PriceLadder.Advance> advances) {

        public Outcome {
            prices = List.copyOf(prices);
            advances = List.copyOf(advances);
        }
    }
}
