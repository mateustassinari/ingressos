package br.com.ingressos.inventory.application;

/**
 * Porta: confere o token que a Fila entrega a quem foi chamado e diz quem é o comprador
 * e em qual sessão ele pode reservar.
 * O Inventário valida sozinho, sem consultar a Fila, para não depender dela no pico.
 */
public interface AdmissionTokenVerifier {

    /**
     * Confere o token e devolve o que ele garante.
     *
     * @throws InvalidAdmissionTokenException se o token não vale
     * @throws AdmissionCheckUnavailableException se o Inventário ainda não tem com o que conferir
     */
    Admission verify(String token);
}
