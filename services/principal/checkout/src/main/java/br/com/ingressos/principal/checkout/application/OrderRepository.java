package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Porta: os pedidos gravados. */
public interface OrderRepository {

    Optional<Order> findById(OrderId id);

    Optional<Order> findByBuyerAndIdempotencyKey(BuyerId buyer, String idempotencyKey);

    /** O pedido deste comprador para a reserva. Pedidos de outros compradores para ela não contam. */
    Optional<Order> findByHoldIdAndBuyer(UUID holdId, BuyerId buyer);

    /** Pedidos com um passo a fazer cuja próxima tentativa já chegou, os mais atrasados primeiro. */
    List<OrderId> findDue(Instant now, int limit);

    /**
     * Grava o pedido novo ou a mudança num pedido existente.
     *
     * @throws ConcurrentOrderUpdateException se o pedido mudou desde que foi lido (a versão não bate)
     */
    void save(Order order);
}
