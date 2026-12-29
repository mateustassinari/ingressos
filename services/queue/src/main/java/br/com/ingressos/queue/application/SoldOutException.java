package br.com.ingressos.queue.application;

/** Não há mais chance para quem entra agora no fim da fila. */
public class SoldOutException extends RuntimeException {

    /** @param forGood se todas as vagas já foram pagas; senão, alguma ainda pode voltar para quem está na frente */
    public SoldOutException(boolean forGood) {
        super(forGood ? "Os ingressos desta sessão esgotaram."
                : "Os ingressos estão todos reservados, e já há gente suficiente esperando uma desistência.");
    }
}
