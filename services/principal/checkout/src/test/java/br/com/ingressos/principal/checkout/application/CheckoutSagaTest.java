package br.com.ingressos.principal.checkout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.principal.checkout.api.PaymentGateway.Result;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.CheckoutDomainEvent;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderPaid;
import br.com.ingressos.principal.checkout.domain.OrderStatus;
import br.com.ingressos.principal.checkout.domain.RefundIssued;
import br.com.ingressos.principal.checkout.domain.SagaStep;
import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

/** A saga inteira com o Inventário e o PSP falsos: cada caminho do ADR 3, sem rede nem banco. */
class CheckoutSagaTest {

    private final InMemoryOrders orders = new InMemoryOrders();
    private final FakeHolds holds = new FakeHolds();
    private final FakePsp psp = new FakePsp();
    private final List<CheckoutDomainEvent> published = new ArrayList<>();
    private Instant now = Instant.parse("2027-02-01T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };
    private final TransactionOperations noTransaction = TransactionOperations.withoutTransaction();
    private final CheckoutSaga saga = new CheckoutSaga(orders, holds, psp, published::add, noTransaction, clock);
    private final CheckoutService checkout = new CheckoutService(orders, saga, noTransaction, clock);
    private final BuyerId buyer = new BuyerId(UUID.randomUUID());
    private final UUID hold = UUID.randomUUID();

    @Test
    void approvedPaymentEndsPaid() {
        Order order = checkout.place(buyer, hold, "key-1").order();

        assertThat(order.status()).isEqualTo(OrderStatus.PAID);
        assertThat(holds.confirms).hasValue(1);
        assertThat(published).singleElement().isInstanceOf(OrderPaid.class);
    }

    @Test
    void declinedPaymentReleasesTheHold() {
        psp.respondWith(Result.DECLINED);

        Order order = checkout.place(buyer, hold, "key-1").order();

        assertThat(order.status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(holds.releases).hasValue(1);
        assertThat(holds.confirms).hasValue(0);
        assertThat(published).isEmpty();
    }

    @Test
    void unavailableHoldIsNeverCharged() {
        holds.startResult = new HoldGateway.Unavailable("EXPIRED");

        Order order = checkout.place(buyer, hold, "key-1").order();

        assertThat(order.status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(order.paymentId()).isNull();
    }

    @Test
    void pendingPaymentWaitsAndThenFinishes() {
        psp.respondWith(Result.PENDING);
        Order order = checkout.place(buyer, hold, "key-1").order();
        assertThat(order.status()).isEqualTo(OrderStatus.AWAITING_PAYMENT);
        assertThat(order.step()).isEqualTo(SagaStep.AWAIT_RESULT);

        checkout.paymentApproved(order.id().value());

        assertThat(checkout.find(order.id(), buyer).status()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void pendingPaymentDeclinedLaterReleasesTheHold() {
        psp.respondWith(Result.PENDING);
        Order order = checkout.place(buyer, hold, "key-1").order();

        checkout.paymentDeclined(order.id().value());
        checkout.paymentDeclined(order.id().value());

        assertThat(checkout.find(order.id(), buyer).status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(holds.releases).hasValue(1);
    }

    /** O pagamento foi aprovado, mas a reserva venceu antes da confirmação: o dinheiro volta. */
    @Test
    void approvalForAnExpiredHoldIsRefunded() {
        holds.confirmResult = false;

        Order order = checkout.place(buyer, hold, "key-1").order();

        assertThat(order.status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(psp.refundCount()).isEqualTo(1);
        assertThat(published).singleElement().isInstanceOf(RefundIssued.class);
    }

    @Test
    void inventoryDownStopsTheSagaUntilTheNextAttempt() {
        holds.failNext = 1;

        Order order = checkout.place(buyer, hold, "key-1").order();

        assertThat(order.status()).isEqualTo(OrderStatus.CREATED);
        assertThat(order.attempts()).isEqualTo(1);
        assertThat(order.lastError()).contains("Inventário fora");
        assertThat(checkout.resumeDue()).as("ainda na espera").isZero();

        now = now.plusSeconds(1);
        assertThat(checkout.resumeDue()).isEqualTo(1);

        assertThat(checkout.find(order.id(), buyer).status()).isEqualTo(OrderStatus.PAID);
    }

    /** A cobrança repetida (a saga caiu depois de cobrar e antes de gravar) usa a mesma chave: cobra uma vez. */
    @Test
    void chargeUsesTheSameKeyOnEveryAttempt() {
        Order order = checkout.place(buyer, hold, "key-1").order();

        var again = psp.charge(order.id().value(), CheckoutSaga.chargeKey(order), order.amount());

        assertThat(again.paymentId()).isEqualTo(order.paymentId());
    }

    @Test
    void sameKeyReturnsTheSameOrder() {
        Order first = checkout.place(buyer, hold, "key-1").order();

        var again = checkout.place(buyer, hold, "key-1");

        assertThat(again.replayed()).isTrue();
        assertThat(again.order().id()).isEqualTo(first.id());
        assertThat(holds.starts).hasValue(1);
    }

    @Test
    void anotherKeyForTheSameHoldIsRejected() {
        checkout.place(buyer, hold, "key-1");

        assertThatThrownBy(() -> checkout.place(buyer, hold, "key-2")).isInstanceOf(OrderForHoldExistsException.class);
    }

    /** Quem sabe o id da reserva de outra pessoa não a impede de pagar. */
    @Test
    void orderOnSomeoneElsesHoldDoesNotBlockTheOwner() {
        holds.owner = buyer;
        var intruder = new BuyerId(UUID.randomUUID());

        Order intruderOrder = checkout.place(intruder, hold, "key-x").order();
        Order ownerOrder = checkout.place(buyer, hold, "key-1").order();

        assertThat(intruderOrder.status()).isEqualTo(OrderStatus.NOT_PAID);
        assertThat(ownerOrder.status()).isEqualTo(OrderStatus.PAID);
        assertThat(psp.chargeCount()).isEqualTo(1);
    }

    @Test
    void sameKeyForAnotherHoldIsRejected() {
        checkout.place(buyer, hold, "key-1");

        assertThatThrownBy(() -> checkout.place(buyer, UUID.randomUUID(), "key-1"))
                .isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void anotherBuyerCannotSeeTheOrder() {
        Order order = checkout.place(buyer, hold, "key-1").order();

        assertThatThrownBy(() -> checkout.find(order.id(), new BuyerId(UUID.randomUUID())))
                .hasMessageContaining("não encontrado");
    }

    @Test
    void waitBetweenAttemptsGrows() {
        holds.failNext = 3;
        Order order = checkout.place(buyer, hold, "key-1").order();
        now = now.plusSeconds(1);
        checkout.resumeDue();
        now = now.plusSeconds(2);
        checkout.resumeDue();

        Order waiting = checkout.find(order.id(), buyer);
        assertThat(waiting.attempts()).isEqualTo(3);
        assertThat(waiting.nextAttemptAt()).isEqualTo(now.plus(Duration.ofSeconds(4)));
    }
}
