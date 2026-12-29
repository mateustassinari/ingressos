package br.com.ingressos.principal.checkout.adapter.persistence;

import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.principal.checkout.domain.OrderStatus;
import br.com.ingressos.principal.checkout.domain.SagaStep;
import br.com.ingressos.shared.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Forma do pedido no banco. Separada do agregado: o domínio não conhece JPA. */
@Entity
@Table(name = "orders", schema = "checkout")
class OrderEntity {

    @Id
    private UUID id;

    @Column(name = "buyer_id")
    private UUID buyerId;

    @Column(name = "hold_id")
    private UUID holdId;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    private SagaStep step;

    @Column(name = "amount_cents")
    private @Nullable Long amountCents;

    @Column(name = "payment_id")
    private @Nullable String paymentId;

    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_error")
    private @Nullable String lastError;

    @Column(name = "created_at")
    private Instant createdAt;

    /** Lock otimista: duas threads não gravam por cima uma da outra o mesmo passo da saga. */
    @Version
    private long version;

    protected OrderEntity() {
    }

    OrderEntity(Order order) {
        this.id = order.id().value();
        this.buyerId = order.buyer().value();
        this.holdId = order.holdId();
        this.idempotencyKey = order.idempotencyKey();
        this.createdAt = order.createdAt();
        copyFrom(order);
    }

    long version() {
        return version;
    }

    OrderStatus status() {
        return status;
    }

    void copyFrom(Order order) {
        this.status = order.status();
        this.step = order.step();
        Money amount = order.amount();
        this.amountCents = amount == null ? null : amount.cents();
        this.paymentId = order.paymentId();
        this.attempts = order.attempts();
        this.nextAttemptAt = order.nextAttemptAt();
        String error = order.lastError();
        this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), 500));
    }

    Order toDomain() {
        Long cents = amountCents;
        return Order.restore(new OrderId(id), new BuyerId(buyerId), holdId, idempotencyKey, createdAt, version,
                status, step, cents == null ? null : Money.ofCents(cents), paymentId, attempts, nextAttemptAt,
                lastError);
    }
}
