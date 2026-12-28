package br.com.ingressos.principal.payment.application;

import java.util.function.BooleanSupplier;

/** Porta: deixa visível no rastro a consulta de uma cobrança pendente, ligada ao pedido que a criou. */
@FunctionalInterface
public interface PendingCheckTrace {

    /** Faz a consulta e devolve o resultado dela. Uma exceção passa adiante. */
    boolean follow(String paymentId, BooleanSupplier check);
}
