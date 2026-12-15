package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.api.PaymentGateway;
import br.com.ingressos.shared.Money;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Meio de pagamento falso: responde o resultado combinado e respeita a Idempotency-Key. */
final class FakePsp implements PaymentGateway {

    private final Map<String, Charge> charges = new ConcurrentHashMap<>();
    private final Map<String, String> refunds = new ConcurrentHashMap<>();
    private volatile Result outcome = Result.APPROVED;

    void respondWith(Result next) {
        this.outcome = next;
    }

    @Override
    public Charge charge(UUID orderId, String idempotencyKey, Money amount) {
        return charges.computeIfAbsent(idempotencyKey, key -> new Charge("fake-" + UUID.randomUUID(), outcome));
    }

    @Override
    public void refund(String paymentId, String idempotencyKey, Money amount) {
        refunds.putIfAbsent(idempotencyKey, paymentId);
    }

    int chargeCount() {
        return charges.size();
    }

    int refundCount() {
        return refunds.size();
    }
}
