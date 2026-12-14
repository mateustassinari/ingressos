package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.shared.Money;
import java.util.UUID;

/**
 * Porta: os passos da saga no Inventário (ADR 3). Todos podem ser repetidos com o mesmo resultado.
 * Falha passageira (rede, timeout, Inventário fora) vira {@link HoldGatewayUnavailableException}; a saga
 * tenta de novo depois.
 */
public interface HoldGateway {

    StartResult startConfirmation(UUID holdId, BuyerId buyer);

    /**
     * Pede a venda dos assentos.
     *
     * @return true se foram vendidos; false se a reserva já não estava aguardando confirmação
     */
    boolean confirm(UUID holdId);

    /** Libera a reserva após a recusa do pagamento. Reserva que já terminou conta como liberada. */
    void releaseForFailedPayment(UUID holdId);

    sealed interface StartResult {
    }

    /** A reserva passou para o prazo longo; {@code total} é o valor travado nela. */
    record Started(Money total) implements StartResult {
    }

    /** A reserva não pode ser paga: venceu, foi liberada ou é de outro comprador. */
    record Unavailable(String reason) implements StartResult {
    }
}
