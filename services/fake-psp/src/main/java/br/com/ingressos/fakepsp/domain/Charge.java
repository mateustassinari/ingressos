package br.com.ingressos.fakepsp.domain;

import java.time.Instant;

/** Uma cobrança no PSP. {@code reference} é o id que o cliente mandou (o pedido) e volta no webhook. */
public record Charge(String id, String reference, long amountCents, ChargeStatus status, Instant createdAt) {

    public Charge decide(ChargeStatus decision) {
        return new Charge(id, reference, amountCents, decision, createdAt);
    }
}
