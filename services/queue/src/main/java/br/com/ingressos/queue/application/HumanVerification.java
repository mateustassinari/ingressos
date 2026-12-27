package br.com.ingressos.queue.application;

/** Porta: o fornecedor que diz se quem pediu para entrar é uma pessoa (ADR 7). Nunca recebe dados da conta. */
public interface HumanVerification {

    /**
     * Confere o token que a página recebeu do fornecedor.
     *
     * @return false se ele recusou
     * @throws VerificationTokenExpiredException se o token já tinha vencido
     * @throws HumanVerificationUnavailableException se não deu para saber: o fornecedor não respondeu, ou o
     *         erro é nosso
     */
    boolean isHuman(String token);
}
