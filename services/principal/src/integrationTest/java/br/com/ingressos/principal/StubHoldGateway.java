package br.com.ingressos.principal;

import br.com.ingressos.principal.checkout.application.HoldGateway;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.shared.Money;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Inventário falso para os testes do principal: toda reserva custa R$ 600 e pode ser paga, menos as
 * marcadas como vencidas. O cliente HTTP de verdade tem teste próprio, no módulo de checkout.
 */
public class StubHoldGateway implements HoldGateway {

    private final Set<UUID> expired = ConcurrentHashMap.newKeySet();

    public void expire(UUID holdId) {
        expired.add(holdId);
    }

    @Override
    public StartResult startConfirmation(UUID holdId, BuyerId buyer) {
        return expired.contains(holdId) ? new Unavailable("EXPIRED") : new Started(Money.of("600"));
    }

    @Override
    public boolean confirm(UUID holdId) {
        return !expired.contains(holdId);
    }

    @Override
    public void releaseForFailedPayment(UUID holdId) {
    }
}
