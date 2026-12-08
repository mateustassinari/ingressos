package br.com.ingressos.principal.catalog.domain;

public enum SectionMode {
    /** Por capacidade (pista): só um número de vagas, sem lugar marcado. */
    GENERAL_ADMISSION,
    /** Numerado: cada assento é escolhido e disputado individualmente. */
    RESERVED_SEATING
}
