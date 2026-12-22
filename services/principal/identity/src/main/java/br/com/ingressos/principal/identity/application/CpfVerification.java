package br.com.ingressos.principal.identity.application;

import br.com.ingressos.principal.identity.domain.Cpf;

/** Porta: o fornecedor que diz se o CPF existe e está regular. Chamada só no cadastro, fora do pico (ADR 8). */
public interface CpfVerification {

    /**
     * Diz se o CPF foi aprovado.
     *
     * @throws CpfVerificationUnavailableException se o fornecedor não respondeu
     */
    boolean isRegular(Cpf cpf);
}
