package br.com.ingressos.queue.domain;

/** Situação de uma posição na fila (ADR 6). */
public enum PositionStatus {
    /** Já tem lugar, mas falta a verificação humana. Não pode ser chamada. */
    PENDING,
    /** Verificada, esperando a vez. */
    WAITING,
    /** Perdeu o lugar. Quem voltar entra no fim da fila, com outra posição. */
    DROPPED
}
