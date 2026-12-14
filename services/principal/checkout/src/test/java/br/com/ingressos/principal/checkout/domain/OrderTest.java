package br.com.ingressos.principal.checkout.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.shared.Money;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderTest {

    private static final Instant NOW = Instant.parse("2027-02-01T12:00:00Z");

    private final Order order = Order.place(OrderId.random(), new BuyerId(UUID.randomUUID()), UUID.randomUUID(),
            "key-1", NOW);

    @Test
    void approvedPaymentEndsPaidWithOrderPaid() {
        order.confirmationStarted(Money.of("600"), NOW);
        order.chargeApproved("pay-1", NOW);
        order.holdConfirmed(NOW);

        assertThat(order.status()).isEqualTo(OrderStatus.PAID);
        assertThat(order.step()).isEqualTo(SagaStep.DONE);
        assertThat(order.pullEvents()).singleElement().isInstanceOfSatisfying(OrderPaid.class, paid -> {
            assertThat(paid.amount()).isEqualTo(Money.of("600"));
            assertThat(paid.paymentId()).isEqualTo("pay-1");
        });
        assertThat(order.pullEvents()).isEmpty();
    }

    @Test
    void declinedPaymentReleasesTheHold() {
        order.confirmationStarted(Money.of("600"), NOW);
        order.chargeDeclined("pay-1", NOW);
        order.holdReleased(NOW);

        assertThat(order.status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(order.pullEvents()).isEmpty();
    }

    @Test
    void unavailableHoldEndsWithoutCharging() {
        order.holdUnavailable(NOW);

        assertThat(order.status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(order.step()).isEqualTo(SagaStep.DONE);
        assertThat(order.paymentId()).isNull();
    }

    @Test
    void approvalForAnExpiredHoldBecomesARefund() {
        order.confirmationStarted(Money.of("600"), NOW);
        order.chargeApproved("pay-1", NOW);
        order.holdConfirmationRejected(NOW);
        order.refunded(NOW);

        assertThat(order.status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(order.pullEvents()).singleElement().isInstanceOf(RefundIssued.class);
    }

    @Test
    void pendingPaymentWaitsForTheResult() {
        order.confirmationStarted(Money.of("600"), NOW);
        order.chargePending("pay-1", NOW);

        assertThat(order.step().needsAction()).isFalse();
        assertThat(order.paymentApproved(NOW)).isTrue();
        assertThat(order.step()).isEqualTo(SagaStep.CONFIRM_HOLD);
        assertThat(order.paymentApproved(NOW)).as("repetição").isFalse();
    }

    /** O PSP recusou, a reserva foi liberada, e depois o PSP mudou de ideia: o dinheiro volta. */
    @Test
    void lateApprovalAfterReleaseBecomesARefund() {
        order.confirmationStarted(Money.of("600"), NOW);
        order.chargePending("pay-1", NOW);
        order.paymentDeclined(NOW);
        order.holdReleased(NOW);

        assertThat(order.paymentApproved(NOW)).isTrue();
        assertThat(order.step()).isEqualTo(SagaStep.REFUND);
    }

    @Test
    void declineOutsideTheWaitIsIgnored() {
        order.confirmationStarted(Money.of("600"), NOW);
        order.chargeApproved("pay-1", NOW);

        assertThat(order.paymentDeclined(NOW)).isFalse();
        assertThat(order.step()).isEqualTo(SagaStep.CONFIRM_HOLD);
    }

    @Test
    void stepsOutOfOrderAreProgrammingErrors() {
        assertThatThrownBy(() -> order.chargeApproved("pay-1", NOW)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> order.holdConfirmed(NOW)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void failedAttemptsWaitLongerUpToAMinute() {
        order.attemptFailed("Inventário fora", NOW);
        assertThat(order.nextAttemptAt()).isEqualTo(NOW.plusSeconds(1));
        order.attemptFailed("Inventário fora", NOW);
        assertThat(order.nextAttemptAt()).isEqualTo(NOW.plusSeconds(2));

        assertThat(Order.backoff(3)).isEqualTo(Duration.ofSeconds(4));
        assertThat(Order.backoff(7)).isEqualTo(Duration.ofSeconds(60));
        assertThat(Order.backoff(50)).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void movingToTheNextStepResetsTheAttempts() {
        order.attemptFailed("Inventário fora", NOW);
        order.confirmationStarted(Money.of("600"), NOW.plusSeconds(5));

        assertThat(order.attempts()).isZero();
        assertThat(order.lastError()).isNull();
        assertThat(order.nextAttemptAt()).isEqualTo(NOW.plusSeconds(5));
    }
}
