package br.com.ingressos.queue.domain;

/** Por que a pessoa perdeu o lugar: a página explica cada caso de um jeito. */
public enum DropReason {
    /** A verificação humana recusou. */
    NOT_HUMAN,
    /** Não confirmou presença nas duas vezes em que foi chamada. */
    ABSENT
}
