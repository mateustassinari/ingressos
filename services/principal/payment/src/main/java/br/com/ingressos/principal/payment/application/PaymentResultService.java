package br.com.ingressos.principal.payment.application;

import br.com.ingressos.principal.checkout.api.PaymentResults;
import br.com.ingressos.principal.payment.domain.PspPayment;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * O resultado de uma cobrança pendente, venha do webhook ou da consulta de segurança, chega ao Checkout
 * por aqui. Repetir é inofensivo: o Checkout ignora um resultado que já conhece.
 */
@Service
public class PaymentResultService {

    private static final Logger log = LoggerFactory.getLogger(PaymentResultService.class);

    /** Cobranças consultadas por rodada. */
    static final int POLL_BATCH = 50;

    private final PspPayments payments;
    private final PspClient psp;
    private final PaymentResults checkout;
    private final TransactionOperations transactions;
    private final Clock clock;
    private final Duration pendingAfter;
    private final PendingCheckTrace trace;

    public PaymentResultService(PspPayments payments, PspClient psp, PaymentResults checkout,
            TransactionOperations transactions, Clock clock,
            @Value("${payment.polling.pending-after}") Duration pendingAfter, PendingCheckTrace trace) {
        this.payments = payments;
        this.psp = psp;
        this.checkout = checkout;
        this.transactions = transactions;
        this.clock = clock;
        this.pendingAfter = pendingAfter;
        this.trace = trace;
    }

    /**
     * Registra a decisão do PSP e avisa o Checkout. O aviso fica fora da transação: a saga chama o
     * Inventário pela rede, e isso não pode acontecer com uma transação aberta.
     *
     * <p>A primeira decisão final vale. A mesma decisão de novo avisa o Checkout outra vez (o aviso
     * anterior pode ter falhado, e o Checkout ignora a repetição); uma decisão diferente depois dela é
     * registrada no log e ignorada, sem mudar o registro da cobrança.
     *
     * @return false se a cobrança não é nossa (o webhook é ignorado)
     */
    public boolean decided(String paymentId, PspPaymentStatus status) {
        if (!status.isFinal()) {
            return true;
        }
        Optional<PspPayment> payment = transactions.execute(tx -> {
            Optional<PspPayment> found = payments.find(paymentId);
            found.filter(p -> !p.status().isFinal())
                    .ifPresent(p -> payments.updateStatus(paymentId, status, clock.instant()));
            return found;
        });
        if (payment == null || payment.isEmpty()) {
            log.warn("Resultado do PSP para uma cobrança desconhecida: {}", paymentId);
            return false;
        }
        PspPaymentStatus previous = payment.get().status();
        if (previous.isFinal() && previous != status) {
            log.warn("O PSP mudou a decisão da cobrança {} de {} para {}; vale a primeira", paymentId, previous,
                    status);
            return true;
        }
        if (status == PspPaymentStatus.APPROVED) {
            checkout.paymentApproved(payment.get().orderId());
        } else {
            checkout.paymentDeclined(payment.get().orderId());
        }
        return true;
    }

    /**
     * A consulta de segurança: cobranças pendentes há tempo demais são consultadas no PSP. Cobre o webhook
     * que se perdeu; sem ela, a saga ficaria esperando até a reserva vencer.
     *
     * @return quantas cobranças tinham sido decididas
     */
    public int pollPending() {
        Instant cutoff = clock.instant().minus(pendingAfter);
        List<PspPayment> pending = transactions.execute(tx -> payments.findPendingCreatedBefore(cutoff, POLL_BATCH));
        int decided = 0;
        for (PspPayment payment : pending == null ? List.<PspPayment>of() : pending) {
            try {
                if (trace.follow(payment.paymentId(), () -> check(payment.paymentId()))) {
                    decided++;
                }
            } catch (PspUnavailableException e) {
                log.warn("Consulta da cobrança {} falhou; tenta na próxima rodada: {}", payment.paymentId(),
                        e.getMessage());
            }
        }
        return decided;
    }

    private boolean check(String paymentId) {
        PspPaymentStatus status = psp.find(paymentId).status();
        if (status.isFinal()) {
            decided(paymentId, status);
        }
        return status.isFinal();
    }
}
