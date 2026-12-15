package br.com.ingressos.principal.checkout.adapter.persistence;

import br.com.ingressos.principal.checkout.application.ConcurrentOrderUpdateException;
import br.com.ingressos.principal.checkout.application.OrderRepository;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** Adaptador da porta {@link OrderRepository} com JPA. */
@Repository
class JpaOrderRepository implements OrderRepository {

    private final OrderJpaRepository jpa;

    JpaOrderRepository(OrderJpaRepository jpa) {
        this.jpa = jpa;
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
            return;
        }
        OrderEntity entity = existing.get();
        if (entity.version() != order.version()) {
            throw new ConcurrentOrderUpdateException("Pedido " + order.id().value() + " mudou desde a leitura");
        }
        entity.copyFrom(order);
        try {
            jpa.saveAndFlush(entity);
        } catch (ObjectOptimisticLockingFailureException sameTime) {
            throw new ConcurrentOrderUpdateException("Pedido " + order.id().value() + " mudou ao mesmo tempo");
        }
    }
}
