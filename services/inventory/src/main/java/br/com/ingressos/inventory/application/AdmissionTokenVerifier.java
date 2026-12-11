package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;

/**
 * Porta: confere o token que a Fila entrega a quem foi chamado e diz quem é o comprador.
 * O Inventário valida sozinho, sem consultar a Fila, para não depender dela no pico.
 */
public interface AdmissionTokenVerifier {

    /**
     * Confere o token e devolve o comprador.
     *
     * @throws InvalidAdmissionTokenException se o token não vale
     */
    BuyerId verify(String token);
}
