package br.com.ingressos.principal.payment.application;

import java.time.Instant;

/** Porta: a situação do PSP, guardada no banco e dividida por todas as instâncias do principal. */
public interface PspHealth {

    boolean isAvailable();

    /**
     * Grava a mudança.
     *
     * @return false se a situação já era essa: outra instância chegou antes
     */
    boolean change(boolean available, Instant now);
}
