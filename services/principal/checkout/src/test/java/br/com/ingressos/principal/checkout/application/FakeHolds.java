package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.shared.Money;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Inventário falso: responde o que o teste combinar e conta as chamadas. */
final class FakeHolds implements HoldGateway {

    StartResult startResult = new Started(Money.of("600"));
    boolean confirmResult = true;
    /** Quantas chamadas seguidas falham como se o Inventário estivesse fora. */
    int failNext;
    final AtomicInteger starts = new AtomicInteger();
    final AtomicInteger confirms = new AtomicInteger();
    final AtomicInteger releases = new AtomicInteger();

    @Override
    public StartResult startConfirmation(UUID holdId, BuyerId buyer) {
        failIfAsked();
        starts.incrementAndGet();
        return startResult;
    }

    @Override
    public boolean confirm(UUID holdId) {
        failIfAsked();
        confirms.incrementAndGet();
        return confirmResult;
    }

    @Override
    public void releaseForFailedPayment(UUID holdId) {
        failIfAsked();
        releases.incrementAndGet();
    }

    private void failIfAsked() {
        if (failNext > 0) {
            failNext--;
            throw new HoldGatewayUnavailableException("Inventário fora (teste)");
        }
    }
}
