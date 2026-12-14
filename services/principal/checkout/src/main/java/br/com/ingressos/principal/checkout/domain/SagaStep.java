package br.com.ingressos.principal.checkout.domain;

/**
 * O próximo passo da saga (ADR 3). Fica gravado no pedido: se o principal cair no meio, a saga
 * continua deste passo quando ele voltar.
 *
 * <pre>
 * START_CONFIRMATION ─▶ CHARGE ─▶ CONFIRM_HOLD ─▶ DONE (pago)
 *        │                │  └─▶ AWAIT_RESULT ─▶ CONFIRM_HOLD ou RELEASE_HOLD
 *        │                └─▶ RELEASE_HOLD ─▶ DONE (não pago)
 *        └─▶ DONE (reserva indisponível: não pago, sem cobrar)
 * CONFIRM_HOLD recusado (reserva venceu) ─▶ REFUND ─▶ DONE (não pago, estornado)
 * </pre>
 */
public enum SagaStep {
    /** Pedir ao Inventário o prazo longo da reserva. */
    START_CONFIRMATION,
    /** Cobrar no PSP. */
    CHARGE,
    /** O PSP ainda não decidiu: a saga espera o resultado chegar. */
    AWAIT_RESULT,
    /** Pagamento aprovado: pedir ao Inventário que venda os assentos. */
    CONFIRM_HOLD,
    /** Pagamento recusado: pedir ao Inventário que libere a reserva. */
    RELEASE_HOLD,
    /** Pagamento aprovado para uma reserva que não existe mais: devolver o dinheiro. */
    REFUND,
    /** Nada mais a fazer. */
    DONE;

    /** Passos em que a saga age sozinha; nos outros, ela espera algo de fora ou acabou. */
    public boolean needsAction() {
        return this != AWAIT_RESULT && this != DONE;
    }
}
