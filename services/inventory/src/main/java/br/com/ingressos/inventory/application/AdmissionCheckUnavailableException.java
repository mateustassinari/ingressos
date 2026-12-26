package br.com.ingressos.inventory.application;

/** O Inventário subiu com a Fila fora do ar e ainda não tem a chave dela: não dá para dizer se o token vale. */
public class AdmissionCheckUnavailableException extends RuntimeException {

    public AdmissionCheckUnavailableException(Throwable cause) {
        super("Não foi possível conferir a sua vez na fila agora. Tente de novo em instantes.", cause);
    }
}
