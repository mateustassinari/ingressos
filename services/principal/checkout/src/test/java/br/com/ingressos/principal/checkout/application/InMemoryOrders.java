package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pedidos em memória, com a mesma regra de versão do adaptador JPA. */
final class InMemoryOrders implements OrderRepository {

    private final Map<OrderId, Order> orders = new ConcurrentHashMap<>();

    @Override
    public Optional<Order> findById(OrderId id) {
        return Optional.ofNullable(orders.get(id)).map(InMemoryOrders::copy);
    }

    @Override
    public Optional<Order> findByBuyerAndIdempotencyKey(BuyerId buyer, String idempotencyKey) {
        return orders.values().stream()
                .filter(o -> o.buyer().equals(buyer) && o.idempotencyKey().equals(idempotencyKey))
                .findFirst().map(InMemoryOrders::copy);
    }

    @Override
    public Optional<Order> findByHoldIdAndBuyer(UUID holdId, BuyerId buyer) {
        return orders.values().stream().filter(o -> o.holdId().equals(holdId) && o.buyer().equals(buyer))
                .findFirst().map(InMemoryOrders::copy);
    }

    @Override
    public List<OrderId> findDue(Instant now, int limit) {
        return orders.values().stream()
                .filter(o -> o.step().needsAction() && !o.nextAttemptAt().isAfter(now))
                .sorted(Comparator.comparing(Order::nextAttemptAt))
                .limit(limit).map(Order::id).toList();
    }

    @Override
    public synchronized void save(Order order) {
        Order current = orders.get(order.id());
        if (current != null && current.version() != order.version()) {
            throw new ConcurrentOrderUpdateException("versão mudou");
        }
        orders.put(order.id(), withVersion(order, current == null ? 0 : order.version() + 1));
    }

    /** Lido do "banco": uma cópia, como o JPA devolveria. */
    private static Order copy(Order o) {
        return withVersion(o, o.version());
    }

    private static Order withVersion(Order o, long version) {
        return Order.restore(o.id(), o.buyer(), o.holdId(), o.idempotencyKey(), o.createdAt(), version, o.status(),
                o.step(), o.amount(), o.paymentId(), o.attempts(), o.nextAttemptAt(), o.lastError());
    }
}
