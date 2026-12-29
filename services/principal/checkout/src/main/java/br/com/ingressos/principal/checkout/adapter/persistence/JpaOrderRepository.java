package br.com.ingressos.principal.checkout.adapter.persistence;

import br.com.ingressos.principal.checkout.application.ConcurrentOrderUpdateException;
import br.com.ingressos.principal.checkout.application.OrderRepository;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.principal.checkout.domain.OrderStatus;
import br.com.ingressos.telemetry.CommittedMetrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** Adaptador da porta {@link OrderRepository} com JPA. */
@Repository
class JpaOrderRepository implements OrderRepository {

    private final OrderJpaRepository jpa;
    private final Clock clock;
    private final OrderGoal goal;
    private final CommittedMetrics.Count created;
    /** Do pedido criado até um fim claro para o comprador. */
    private final Map<OrderStatus, CommittedMetrics.Durations> finished = new EnumMap<>(OrderStatus.class);

    JpaOrderRepository(OrderJpaRepository jpa, Clock clock, OrderGoal goal, CommittedMetrics metrics) {
        this.jpa = jpa;
        this.clock = clock;
        this.goal = goal;
        this.created = metrics.count("ingressos.orders.created");
        for (var end : List.of(OrderStatus.PAID, OrderStatus.NOT_PAID)) {
            finished.put(end, metrics.durations("ingressos.orders.finished", "outcome", end.name()));
        }
    }

    @Override
    public Optional<Order> findById(OrderId id) {
        return jpa.findById(id.value()).map(OrderEntity::toDomain);
    }

    @Override
    public Optional<Order> findByBuyerAndIdempotencyKey(BuyerId buyer, String idempotencyKey) {
        return jpa.findByBuyerIdAndIdempotencyKey(buyer.value(), idempotencyKey).map(OrderEntity::toDomain);
    }

    @Override
    public Optional<Order> findByHoldIdAndBuyer(UUID holdId, BuyerId buyer) {
        return jpa.findByHoldIdAndBuyerId(holdId, buyer.value()).map(OrderEntity::toDomain);
    }

    @Override
    public List<OrderId> findDue(Instant now, int limit) {
        return jpa.findDue(now, Limit.of(limit)).stream().map(OrderId::new).toList();
    }

    /**
     * Pedido novo: insere (o índice único recusa um segundo pedido para a mesma reserva). Pedido existente:
     * a versão lida pela saga precisa ser a do banco; se não for, outra thread o mudou antes. O {@code @Version}
     * cobre o caso de as duas transações chegarem aqui ao mesmo tempo.
     */
    @Override
    public void save(Order order) {
        Optional<OrderEntity> existing = jpa.findById(order.id().value());
        if (existing.isEmpty()) {
            jpa.saveAndFlush(new OrderEntity(order));
            created.add();
            return;
        }
        OrderEntity entity = existing.get();
        if (entity.version() != order.version()) {
            throw new ConcurrentOrderUpdateException("Pedido " + order.id().value() + " mudou desde a leitura");
        }
        OrderStatus before = entity.status();
        entity.copyFrom(order);
        try {
            jpa.saveAndFlush(entity);
        } catch (ObjectOptimisticLockingFailureException sameTime) {
            throw new ConcurrentOrderUpdateException("Pedido " + order.id().value() + " mudou ao mesmo tempo");
        }
        CommittedMetrics.Durations end = finished.get(order.status());
        if (end != null && before != order.status()) {
            Duration took = Duration.between(order.createdAt(), Instant.now(clock));
            end.record(took);
            goal.finished(order.id(), took);
        }
    }
}
