package br.com.ingressos.principal.payment.adapter.persistence;

import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

interface PspPaymentJpaRepository extends JpaRepository<PspPaymentEntity, String> {

    List<PspPaymentEntity> findByStatusAndCreatedAtBeforeOrderByCreatedAt(PspPaymentStatus status, Instant cutoff,
            Limit limit);
}
