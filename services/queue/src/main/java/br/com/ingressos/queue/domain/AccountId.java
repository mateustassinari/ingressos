package br.com.ingressos.queue.domain;

import java.util.UUID;

/** Conta logada. Cada CPF tem uma conta só (ADR 8): um lugar por conta é um lugar por CPF. */
public record AccountId(UUID value) {
}
