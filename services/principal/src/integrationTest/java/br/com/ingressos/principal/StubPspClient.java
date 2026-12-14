package br.com.ingressos.principal;

import br.com.ingressos.principal.payment.application.PspClient;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PSP falso para os testes do principal: cobra com o status combinado e respeita a Idempotency-Key. A
 * consulta devolve o que o teste decidir, para simular o webhook perdido.
 */
public class StubPspClient implements PspClient {

    private final Map<String, PspCharge> charges = new ConcurrentHashMap<>();
    private final Map<String, PspPaymentStatus> decided = new ConcurrentHashMap<>();
    private volatile PspPaymentStatus outcome = PspPaymentStatus.APPROVED;

    public void respondWith(PspPaymentStatus next) {
        this.outcome = next;
    }

    /** A decisão que a consulta passa a mostrar para esta cobrança. */
    public void decide(String paymentId, PspPaymentStatus status) {
        decided.put(paymentId, status);
    }

    @Override
    public PspCharge charge(String idempotencyKey, UUID orderId, long amountCents) {
        return charges.computeIfAbsent(idempotencyKey, key -> new PspCharge("ch_" + UUID.randomUUID(), outcome));
    }

    @Override
    public PspCharge find(String paymentId) {
        return new PspCharge(paymentId, decided.getOrDefault(paymentId, PspPaymentStatus.PENDING));
    }

    @Override
    public void refund(String idempotencyKey, String paymentId, long amountCents) {
    }
}
