package br.com.ingressos.principal.payment.domain;

/** O status de uma cobrança no PSP, já traduzido para o nosso modelo. */
public enum PspPaymentStatus {
    PENDING,
    APPROVED,
    DECLINED;

    public boolean isFinal() {
        return this != PENDING;
    }
}
