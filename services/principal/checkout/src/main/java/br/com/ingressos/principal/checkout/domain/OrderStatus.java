package br.com.ingressos.principal.checkout.domain;

/** O que o comprador vê do pedido. Os passos internos da saga ficam em {@link SagaStep}. */
public enum OrderStatus {
    /** Pedido criado; a reserva ainda não passou para o prazo longo. */
    CREATED,
    /** Reserva no prazo longo; o pagamento está sendo resolvido. */
    AWAITING_PAYMENT,
    /** Pago, e os assentos foram vendidos. */
    PAID,
    /** Não pago: o PSP recusou, a reserva venceu, ou o pagamento chegou tarde e foi estornado. */
    NOT_PAID
}
