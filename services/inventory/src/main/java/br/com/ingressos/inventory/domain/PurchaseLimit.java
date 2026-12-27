package br.com.ingressos.inventory.domain;

/**
 * Quantos ingressos uma conta pode ter numa sessão, somando o que está reservado e o que já foi comprado. Uma reserva
 * que vence ou é liberada deixa de contar.
 */
public record PurchaseLimit(int seats) {

    public PurchaseLimit {
        if (seats < 1) {
            throw new IllegalArgumentException("O limite de ingressos por conta precisa ser de pelo menos 1");
        }
    }

    /**
     * O pedido que passa do limite é recusado inteiro: quem quer quatro lugares juntos não quer receber dois.
     *
     * @param taken quantos a conta já tem na sessão
     * @throws PurchaseLimitExceededException se não couberem todos
     */
    public void check(int taken, int requested) {
        if (taken + requested > seats) {
            throw new PurchaseLimitExceededException(seats, Math.max(0, seats - taken));
        }
    }
}
