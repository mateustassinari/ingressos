package br.com.ingressos.principal.checkout.adapter.payment;

import br.com.ingressos.principal.checkout.application.PaymentGateway;
import br.com.ingressos.shared.Money;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provisório: um PSP falso dentro do processo, para a saga existir antes do PSP de verdade. Responde
 * sempre o resultado configurado ({@code checkout.fake-psp.outcome}) e respeita a Idempotency-Key: a mesma
 * chave devolve a mesma cobrança. O módulo de Pagamento, com o PSP falso por HTTP e o webhook, substitui
 * este adaptador.
 */
public class FakePaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(FakePaymentGateway.class);

    private final Map<String, Charge> charges = new ConcurrentHashMap<>();
    private final Map<String, String> refunds = new ConcurrentHashMap<>();
    private volatile Result outcome;

    public FakePaymentGateway(Result outcome) {
        this.outcome = outcome;
    }

    /** Muda o resultado das próximas cobranças (usado pelos testes). */
    public void respondWith(Result next) {
        this.outcome = next;
    }

    @Override
    public Charge charge(String idempotencyKey, Money amount) {
        return charges.computeIfAbsent(idempotencyKey, key -> {
            var charge = new Charge("fake-" + UUID.randomUUID(), outcome);
            log.info("PSP falso: cobrança {} de {} ({})", charge.paymentId(), amount, charge.result());
            return charge;
        });
    }

    @Override
    public void refund(String paymentId, String idempotencyKey, Money amount) {
        if (refunds.putIfAbsent(idempotencyKey, paymentId) == null) {
            log.info("PSP falso: estorno de {} no pagamento {}", amount, paymentId);
        }
    }

    /** Quantos estornos diferentes foram feitos (usado pelos testes). */
    public int refundCount() {
        return refunds.size();
    }
}
