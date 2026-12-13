package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.HoldStatus;

/**
 * A reserva não está no estado que o comando pede: por exemplo, confirmar uma reserva que já expirou.
 * Leva o estado atual, para o Checkout decidir o que fazer (uma reserva expirada com pagamento
 * aprovado vira estorno). A borda HTTP devolve 409.
 */
public class HoldNotActiveException extends RuntimeException {

    private final HoldStatus status;

    public HoldNotActiveException(String message, HoldStatus status) {
        super(message);
        this.status = status;
    }

    public HoldStatus status() {
        return status;
    }
}
