package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.api.PaymentResults;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.NotFoundException;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Os casos de uso do Checkout: criar o pedido, consultá-lo, receber o resultado do pagamento e retomar sagas. */
@Service
public class CheckoutService implements PaymentResults {

    /** Pedidos retomados por rodada da tarefa agendada. */
    static final int RECOVERY_BATCH = 50;

    private final OrderRepository orders;
    private final CheckoutSaga saga;
    private final TransactionOperations transactions;
    private final Clock clock;

    public CheckoutService(OrderRepository orders, CheckoutSaga saga, TransactionOperations transactions,
            Clock clock) {
        this.orders = orders;
        this.saga = saga;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * O comprador pede para pagar uma reserva. Cria o pedido e avança a saga até ela precisar esperar.
     *
     * <p>Um pedido por reserva e comprador. A mesma Idempotency-Key devolve o mesmo pedido (o app repetiu o
     * pedido por timeout); outra chave para a mesma reserva é recusada.
     *
     * <p>O pedido de outro comprador para a mesma reserva não bloqueia o dono: o Inventário recusa a
     * reserva alheia no primeiro passo da saga, e esse pedido termina como não pago. Se a unicidade fosse
     * só pela reserva, quem soubesse o id da reserva de outra pessoa a impediria de pagar.
     */
    public Placement place(BuyerId buyer, UUID holdId, String idempotencyKey) {
        Optional<Order> previous = transactions.execute(status ->
                orders.findByBuyerAndIdempotencyKey(buyer, idempotencyKey));
        if (previous != null && previous.isPresent()) {
            return replay(previous.get(), holdId);
        }
        Order order = Order.place(OrderId.random(), buyer, holdId, idempotencyKey, clock.instant());
        try {
            transactions.executeWithoutResult(status -> {
                if (orders.findByHoldIdAndBuyer(holdId, buyer).isPresent()) {
                    throw new OrderForHoldExistsException("Já existe um pedido para esta reserva");
                }
                orders.save(order);
            });
        } catch (DataIntegrityViolationException sameTime) {
            // Outra requisição criou um pedido para a mesma reserva ou com a mesma chave no mesmo instante.
            Optional<Order> winner = transactions.execute(status ->
                    orders.findByBuyerAndIdempotencyKey(buyer, idempotencyKey));
            if (winner != null && winner.isPresent()) {
                return replay(winner.get(), holdId);
            }
            throw new OrderForHoldExistsException("Já existe um pedido para esta reserva");
        }
        return new Placement(saga.advance(order.id()), false);
    }

    /** O pedido, se for deste comprador; o de outro comprador responde como inexistente. */
    public Order find(OrderId id, BuyerId buyer) {
        Order order = transactions.execute(status -> orders.findById(id).orElse(null));
        if (order == null || !order.buyer().equals(buyer)) {
            throw new NotFoundException("Pedido não encontrado: " + id.value());
        }
        return order;
    }

    @Override
    public void paymentApproved(UUID orderId) {
        onResult(new OrderId(orderId), order -> order.paymentApproved(clock.instant()));
    }

    @Override
    public void paymentDeclined(UUID orderId) {
        onResult(new OrderId(orderId), order -> order.paymentDeclined(clock.instant()));
    }

    /**
     * Retoma as sagas paradas num passo cuja próxima tentativa já chegou.
     *
     * @return quantos pedidos foram retomados
     */
    public int resumeDue() {
        List<OrderId> due = transactions.execute(status -> orders.findDue(clock.instant(), RECOVERY_BATCH));
        if (due == null) {
            return 0;
        }
        due.forEach(saga::advance);
        return due.size();
    }

    /** Aplica o resultado do pagamento (se ele muda alguma coisa) e deixa a saga seguir. */
    private void onResult(OrderId id, Predicate<Order> change) {
        transactions.executeWithoutResult(status -> {
            Order order = orders.findById(id).orElseThrow(() -> new NotFoundException("Pedido não encontrado: " + id.value()));
            if (change.test(order)) {
                orders.save(order);
            }
        });
        saga.advance(id);
    }

    private Placement replay(Order order, UUID holdId) {
        if (!order.holdId().equals(holdId)) {
            throw new DomainRuleViolation(
                    "Esta Idempotency-Key já foi usada com outra reserva; gere uma chave nova para um pedido novo");
        }
        return new Placement(saga.advance(order.id()), true);
    }

    /** O pedido e se ele veio de uma repetição com a mesma Idempotency-Key. */
    public record Placement(Order order, boolean replayed) {
    }
}
