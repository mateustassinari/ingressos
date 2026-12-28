package br.com.ingressos.principal.payment.adapter.persistence;

import br.com.ingressos.principal.payment.domain.PspPayment;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import br.com.ingressos.shared.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "psp_payment", schema = "payment")
class PspPaymentEntity {

    @Id
    @Column(name = "payment_id")
    private String paymentId;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "amount_cents")
    private long amountCents;

    @Enumerated(EnumType.STRING)
    private PspPaymentStatus status;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** O rastro do pedido que criou a cobrança (ADR 15). Fica fora do domínio: nenhuma regra depende dele. */
    @Column(name = "trace_parent")
    private @Nullable String traceParent;

    protected PspPaymentEntity() {
    }

    PspPaymentEntity(PspPayment payment, @Nullable String traceParent) {
        this.paymentId = payment.paymentId();
        this.orderId = payment.orderId();
        this.amountCents = payment.amount().cents();
        this.status = payment.status();
        this.createdAt = payment.createdAt();
        this.updatedAt = payment.createdAt();
        this.traceParent = traceParent;
    }

    void decide(PspPaymentStatus decided, Instant now) {
        this.status = decided;
        this.updatedAt = now;
    }

    PspPayment toDomain() {
        return new PspPayment(paymentId, orderId, Money.ofCents(amountCents), status, createdAt);
    }
}
