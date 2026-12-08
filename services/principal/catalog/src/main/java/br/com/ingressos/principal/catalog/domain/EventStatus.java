package br.com.ingressos.principal.catalog.domain;

/**
 * Ciclo do evento no v1. Recusa volta para {@code DRAFT} com o motivo.
 * Cancelamento e adiamento estão modelados no domínio, mas fora do que é construído no v1.
 */
public enum EventStatus {
    DRAFT,
    SUBMITTED,
    APPROVED
}
