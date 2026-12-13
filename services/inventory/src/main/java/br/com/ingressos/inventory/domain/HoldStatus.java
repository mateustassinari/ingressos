package br.com.ingressos.inventory.domain;

/**
 * Estados da reserva.
 *
 * <pre>
 * ACTIVE ──▶ AWAITING_CONFIRMATION ──▶ CONFIRMED
 *   │                │
 *   ├──▶ RELEASED ◀──┤   (o comprador desistiu, ou o pagamento falhou)
 *   └──▶ EXPIRED  ◀──┘   (prazo normal, ou prazo longo do pagamento)
 * </pre>
 */
public enum HoldStatus {
    /** Assentos retidos, prazo normal correndo. */
    ACTIVE,
    /** O Checkout iniciou o pagamento: a reserva só vence no prazo longo. */
    AWAITING_CONFIRMATION,
    /** Pagamento confirmado: os assentos foram vendidos. */
    CONFIRMED,
    /** Liberada antes do prazo: os assentos voltaram ao estoque na hora. */
    RELEASED,
    /** O prazo venceu sem pagamento: os assentos voltaram ao estoque. */
    EXPIRED
}
