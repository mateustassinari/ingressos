package br.com.ingressos.queue.domain;

/** Situação de uma posição na fila (ADR 6). */
public enum PositionStatus {
    /** Já tem lugar, mas falta a verificação humana. Não pode ser chamada. */
    PENDING,
    /** Verificada, esperando a vez. Quem está na segunda chance também espera aqui. */
    WAITING,
    /** Chegou a vez: tem um prazo para confirmar que está ali. */
    CALLED,
    /** Confirmou presença e pode comprar até o prazo do token da fila. */
    ADMITTED,
    /** Perdeu o lugar. Quem voltar entra no fim da fila, com outra posição. */
    DROPPED
}
