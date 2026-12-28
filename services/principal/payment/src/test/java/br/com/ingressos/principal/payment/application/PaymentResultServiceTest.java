package br.com.ingressos.principal.payment.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.checkout.api.PaymentResults;
import br.com.ingressos.principal.payment.domain.PspPayment;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import br.com.ingressos.shared.Money;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class PaymentResultServiceTest {

    private static final Instant NOW = Instant.parse("2027-02-01T12:00:00Z");

    private final InMemoryPayments payments = new InMemoryPayments();
    private final List<String> notified = new ArrayList<>();
    private final PaymentResultService results = new PaymentResultService(payments, new NoPsp(),
            new PaymentResults() {
                @Override
                public void paymentApproved(UUID orderId) {
                    notified.add("APPROVED");
                }

                @Override
                public void paymentDeclined(UUID orderId) {
                    notified.add("DECLINED");
                }
            },
            TransactionOperations.withoutTransaction(), Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(2),
            (paymentId, check) -> check.getAsBoolean());

    @Test
    void firstFinalDecisionIsRecordedAndNotified() {
        payments.add("pay-1");

        results.decided("pay-1", PspPaymentStatus.APPROVED);

        assertThat(payments.status("pay-1")).isEqualTo(PspPaymentStatus.APPROVED);
        assertThat(notified).containsExactly("APPROVED");
    }

    /** O aviso anterior pode ter falhado: a mesma decisão avisa o Checkout de novo, que ignora a repetição. */
    @Test
    void sameDecisionAgainNotifiesAgain() {
        payments.add("pay-1");
        results.decided("pay-1", PspPaymentStatus.APPROVED);

        results.decided("pay-1", PspPaymentStatus.APPROVED);

        assertThat(notified).containsExactly("APPROVED", "APPROVED");
    }

    /** Uma decisão diferente depois da primeira não muda o registro nem chega ao Checkout. */
    @Test
    void laterDifferentDecisionIsIgnored() {
        payments.add("pay-1");
        results.decided("pay-1", PspPaymentStatus.APPROVED);

        results.decided("pay-1", PspPaymentStatus.DECLINED);

        assertThat(payments.status("pay-1")).isEqualTo(PspPaymentStatus.APPROVED);
        assertThat(notified).containsExactly("APPROVED");
    }

    @Test
    void unknownPaymentIsIgnored() {
        assertThat(results.decided("pay-nao-existe", PspPaymentStatus.APPROVED)).isFalse();
        assertThat(notified).isEmpty();
    }

    private static final class InMemoryPayments implements PspPayments {
        private final Map<String, PspPayment> payments = new HashMap<>();

        void add(String paymentId) {
            payments.put(paymentId, new PspPayment(paymentId, UUID.randomUUID(), Money.of("600"),
                    PspPaymentStatus.PENDING, NOW));
        }

        PspPaymentStatus status(String paymentId) {
            return payments.get(paymentId).status();
        }

        @Override
        public void saveIfAbsent(PspPayment payment) {
            payments.putIfAbsent(payment.paymentId(), payment);
        }

        @Override
        public Optional<PspPayment> find(String paymentId) {
            return Optional.ofNullable(payments.get(paymentId));
        }

        @Override
        public void updateStatus(String paymentId, PspPaymentStatus status, Instant now) {
            PspPayment p = payments.get(paymentId);
            payments.put(paymentId, new PspPayment(p.paymentId(), p.orderId(), p.amount(), status, p.createdAt()));
        }

        @Override
        public List<PspPayment> findPendingCreatedBefore(Instant cutoff, int limit) {
            return List.of();
        }
    }

    private static final class NoPsp implements PspClient {
        @Override
        public PspCharge charge(String idempotencyKey, UUID orderId, long amountCents) {
            throw new UnsupportedOperationException();
        }

        @Override
        public PspCharge find(String paymentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void refund(String idempotencyKey, String paymentId, long amountCents) {
            throw new UnsupportedOperationException();
        }
    }
}
