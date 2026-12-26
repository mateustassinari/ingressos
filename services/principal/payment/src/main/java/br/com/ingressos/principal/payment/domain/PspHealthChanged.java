package br.com.ingressos.principal.payment.domain;

import java.time.Instant;

/** O PSP caiu ou voltou. A Fila para de chamar pessoas enquanto ele está fora (ADR 10). */
public record PspHealthChanged(boolean available, Instant changedAt) {
}
