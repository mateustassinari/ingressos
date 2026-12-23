package br.com.ingressos.queue.adapter.verification;

import br.com.ingressos.queue.application.HumanVerification;

/** Fornecedor falso para a máquina local: recusa os tokens que começam com {@code robot} e aprova o resto. */
public final class FakeHumanVerification implements HumanVerification {

    @Override
    public boolean isHuman(String token) {
        return !token.startsWith("robot");
    }
}
