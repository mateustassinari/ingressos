package br.com.ingressos.principal.payment.application;

/** Porta: o circuit breaker desta instância. Aberto, ninguém chama o PSP, e as cobranças falham na hora. */
public interface PspCircuit {

    boolean isOpen();

    void open();

    void close();

    /** Pergunta ao PSP se ele está no ar, sem cobrar ninguém. Funciona com o circuito aberto. */
    boolean probe();
}
