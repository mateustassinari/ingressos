package br.com.ingressos.inventory.adapter.queue;

import br.com.ingressos.inventory.application.AdmissionTokenVerifier;
import br.com.ingressos.inventory.application.InvalidAdmissionTokenException;
import br.com.ingressos.inventory.domain.BuyerId;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Provisório: o "token" é o próprio id do comprador, sem assinatura. Serve para exercitar a reserva
 * antes de a Fila existir; o token assinado (CPF, sessão e validade) substitui este adaptador.
 */
@Component
class FakeAdmissionTokenVerifier implements AdmissionTokenVerifier {

    @Override
    public BuyerId verify(String token) {
        try {
            return new BuyerId(UUID.fromString(token.strip()));
        } catch (IllegalArgumentException e) {
            throw new InvalidAdmissionTokenException("Token da fila inválido");
        }
    }
}
