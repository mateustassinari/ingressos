package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;

/** O pedido passa do limite de ingressos da conta na sessão. Nada é reservado. */
public class PurchaseLimitExceededException extends DomainRuleViolation {

    private final int remaining;

    public PurchaseLimitExceededException(int limit, int remaining) {
        super("O limite é de " + limit + " ingressos por conta nesta sessão. "
                + (remaining == 0 ? "Você já chegou nele" : "Você ainda pode pegar " + remaining));
        this.remaining = remaining;
    }

    /** Quantos a conta ainda pode pegar. */
    public int remaining() {
        return remaining;
    }
}
