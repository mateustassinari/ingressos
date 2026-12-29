package br.com.ingressos.queue.domain;

/** Por que a pessoa perdeu o lugar: a página explica cada caso de um jeito. */
public enum DropReason {
    /** A verificação humana recusou. */
    NOT_HUMAN,
    /** Não confirmou presença nas duas vezes em que foi chamada. */
    ABSENT,
    /** Confirmou presença, mas o tempo para reservar acabou. Também acontece com quem já comprou. */
    TIME_OVER,
    /** Os ingressos acabaram, e quem está na frente já basta para os que ainda podem voltar. */
    SOLD_OUT
}
