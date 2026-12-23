package br.com.ingressos.queue.application;

/** Porta: o fornecedor que diz se quem pediu para entrar é uma pessoa (ADR 7). Nunca recebe dados da conta. */
public interface HumanVerification {

    /**
     * Confere o token que a página recebeu do fornecedor.
     *
     * @return false se ele recusou
     * @throws HumanVerificationUnavailableException se o fornecedor não respondeu
     */
    boolean isHuman(String token);
}
