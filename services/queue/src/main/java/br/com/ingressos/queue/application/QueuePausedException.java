package br.com.ingressos.queue.application;

/** A pessoa confirmou presença durante a pausa. O lugar e a vez dela continuam guardados. */
public class QueuePausedException extends RuntimeException {

    public QueuePausedException() {
        super("O pagamento está instável, e a fila está parada. A sua vez está guardada: espere a fila voltar.");
    }
}
