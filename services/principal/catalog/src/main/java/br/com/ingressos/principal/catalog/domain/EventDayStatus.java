package br.com.ingressos.principal.catalog.domain;

public enum EventDayStatus {
    /** Em montagem: setores e lotes podem mudar. */
    DRAFT,
    /** Venda agendada: configuração congelada no v1. */
    PUBLISHED
}
