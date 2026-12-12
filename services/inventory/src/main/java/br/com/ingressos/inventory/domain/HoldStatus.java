package br.com.ingressos.inventory.domain;

public enum HoldStatus {
    /** Assentos retidos, prazo correndo. */
    ACTIVE,
    /** O comprador desistiu: os assentos voltaram ao estoque na hora. */
    RELEASED,
    /** O prazo venceu sem pagamento: os assentos voltaram ao estoque. */
    EXPIRED
}
