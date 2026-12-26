package br.com.ingressos.fakepsp.application;

/** O PSP falso está simulando uma queda: não cobra, não consulta e não estorna. */
public class PspDownException extends RuntimeException {

    public PspDownException() {
        super("PSP fora do ar (simulado)");
    }
}
