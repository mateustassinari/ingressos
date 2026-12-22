package br.com.ingressos.principal.identity.application;

/** O fornecedor da verificação de CPF está fora do ar. Sem verificação, a conta não é criada. */
public class CpfVerificationUnavailableException extends RuntimeException {

    public CpfVerificationUnavailableException() {
        super("Não foi possível verificar o CPF agora. Tente de novo em alguns minutos.");
    }
}
