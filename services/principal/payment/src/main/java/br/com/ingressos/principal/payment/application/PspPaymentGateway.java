package br.com.ingressos.principal.payment.application;

import br.com.ingressos.principal.checkout.api.PaymentGateway;
import br.com.ingressos.principal.checkout.api.PaymentGatewayUnavailableException;
import br.com.ingressos.principal.payment.domain.PspPayment;
import br.com.ingressos.shared.Money;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * A porta de pagamento do Checkout, feita com o PSP. Grava cada cobrança, para que o webhook (que só
 * traz o id do PSP) encontre o pedido dela.
 */
@Service
public class PspPaymentGateway implements PaymentGateway {

    private final PspClient psp;
    private final PspPayments payments;
    private final TransactionOperations transactions;
    private final Clock clock;

    public PspPaymentGateway(PspClient psp, PspPayments payments, TransactionOperations transactions, Clock clock) {
        this.psp = psp;
        this.payments = payments;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public Charge charge(UUID orderId, String idempotencyKey, Money amount) {
        PspClient.PspCharge charge;
        try {
            charge = psp.charge(idempotencyKey, orderId, amount.cents());
        } catch (PspUnavailableException e) {
            throw new PaymentGatewayUnavailableException("PSP indisponível", e);
        }
        transactions.executeWithoutResult(status -> payments.saveIfAbsent(
                new PspPayment(charge.paymentId(), orderId, amount, charge.status(), clock.instant())));
        return new Charge(charge.paymentId(), switch (charge.status()) {
            case APPROVED -> Result.APPROVED;
            case DECLINED -> Result.DECLINED;
            case PENDING -> Result.PENDING;
        });
    }

    @Override
    public void refund(String paymentId, String idempotencyKey, Money amount) {
        try {
            psp.refund(idempotencyKey, paymentId, amount.cents());
        } catch (PspUnavailableException e) {
            throw new PaymentGatewayUnavailableException("PSP indisponível", e);
        }
    }
}
