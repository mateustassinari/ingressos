package br.com.ingressos.principal.checkout.adapter.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface OrderJpaRepository extends JpaRepository<OrderEntity, UUID> {

    Optional<OrderEntity> findByBuyerIdAndIdempotencyKey(UUID buyerId, String idempotencyKey);

    Optional<OrderEntity> findByHoldIdAndBuyerId(UUID holdId, UUID buyerId);

    @Query("""
            SELECT o.id FROM OrderEntity o
            WHERE o.step NOT IN (br.com.ingressos.principal.checkout.domain.SagaStep.AWAIT_RESULT,
                                 br.com.ingressos.principal.checkout.domain.SagaStep.DONE)
              AND o.nextAttemptAt <= :now
            ORDER BY o.nextAttemptAt
            """)
    List<UUID> findDue(Instant now, Limit limit);
}
