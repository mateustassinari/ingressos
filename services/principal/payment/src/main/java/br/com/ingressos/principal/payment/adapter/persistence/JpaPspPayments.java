package br.com.ingressos.principal.payment.adapter.persistence;

import br.com.ingressos.principal.payment.application.PspPayments;
import br.com.ingressos.principal.payment.domain.PspPayment;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import br.com.ingressos.telemetry.CommittedMetrics;
import br.com.ingressos.telemetry.StoredTrace;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;

@Repository
class JpaPspPayments implements PspPayments {

    private final PspPaymentJpaRepository jpa;
    private final Map<PspPaymentStatus, CommittedMetrics.Count> decisions = new EnumMap<>(PspPaymentStatus.class);

    JpaPspPayments(PspPaymentJpaRepository jpa, CommittedMetrics metrics) {
        this.jpa = jpa;
        for (var status : PspPaymentStatus.values()) {
            if (status.isFinal()) {
                decisions.put(status, metrics.count("ingressos.payments", "result", status.name()));
            }
        }
    }

    @Override
    public void saveIfAbsent(PspPayment payment) {
        if (!jpa.existsById(payment.paymentId())) {
            jpa.save(new PspPaymentEntity(payment, StoredTrace.current()));
            count(payment.status());
        }
    }

    @Override
    public Optional<PspPayment> find(String paymentId) {
        return jpa.findById(paymentId).map(PspPaymentEntity::toDomain);
    }

    @Override
    public void updateStatus(String paymentId, PspPaymentStatus status, Instant now) {
        jpa.findById(paymentId).ifPresent(entity -> {
            entity.decide(status, now);
            count(status);
        });
    }

    private void count(PspPaymentStatus status) {
        CommittedMetrics.Count decision = decisions.get(status);
        if (decision != null) {
            decision.add();
        }
    }

    @Override
    public List<PspPayment> findPendingCreatedBefore(Instant cutoff, int limit) {
        return jpa.findByStatusAndCreatedAtBeforeOrderByCreatedAt(PspPaymentStatus.PENDING, cutoff, Limit.of(limit))
                .stream().map(PspPaymentEntity::toDomain).toList();
    }
}
