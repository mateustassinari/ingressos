package br.com.ingressos.principal.checkout.application;

import br.com.ingressos.principal.checkout.api.PaymentGateway;
import br.com.ingressos.principal.checkout.api.PaymentGatewayUnavailableException;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.principal.checkout.domain.SagaStep;
import br.com.ingressos.shared.Money;
import br.com.ingressos.shared.NotFoundException;
import java.time.Clock;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Conduz a saga do pagamento (ADR 3): executa o passo atual do pedido, grava o resultado e segue para o
 * próximo, até a saga precisar esperar (o resultado do PSP, ou uma nova tentativa) ou terminar.
 *
 * <p><b>Rede fora da transação.</b> Cada passo lê o pedido numa transação, chama o Inventário ou o PSP
 * sem transação aberta e grava o resultado noutra transação. Uma transação esperando o PSP seguraria uma
 * conexão do banco durante toda a demora dele.
 *
 * <p><b>Duas threads no mesmo pedido</b> (a requisição do comprador e a retomada agendada, por exemplo):
 * as duas podem fazer a mesma chamada, que é idempotente dos dois lados, mas só uma grava o resultado. A
 * outra recebe {@link ConcurrentOrderUpdateException}, relê o pedido e continua de onde ele está.
 */
@Service
public class CheckoutSaga {

    private static final Logger log = LoggerFactory.getLogger(CheckoutSaga.class);

    /** Limite de voltas por chamada: a saga inteira tem no máximo quatro passos seguidos. */
    private static final int MAX_STEPS = 10;

    private final OrderRepository orders;
    private final HoldGateway holds;
    private final PaymentGateway payments;
    private final CheckoutEventPublisher events;
    private final TransactionOperations transactions;
    private final Clock clock;

    public CheckoutSaga(OrderRepository orders, HoldGateway holds, PaymentGateway payments,
            CheckoutEventPublisher events, TransactionOperations transactions, Clock clock) {
        this.orders = orders;
        this.holds = holds;
        this.payments = payments;
        this.events = events;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * Avança o pedido o quanto puder agora.
     *
     * @return o pedido como ficou: terminado, esperando o PSP, ou aguardando uma nova tentativa
     */
    public Order advance(OrderId id) {
        for (int i = 0; i < MAX_STEPS; i++) {
            Order order = load(id);
            if (!order.step().needsAction()) {
                return order;
            }
            Outcome outcome = execute(order);
            try {
                transactions.executeWithoutResult(status -> apply(id, order.version(), outcome.change()));
            } catch (ConcurrentOrderUpdateException lostRace) {
                continue;
            }
            if (outcome.failed()) {
                return load(id);
            }
        }
        return load(id);
    }

    /** Faz a chamada externa do passo atual e devolve a mudança a aplicar no pedido. */
    private Outcome execute(Order order) {
        SagaStep step = order.step();
        try {
            return switch (step) {
                case START_CONFIRMATION -> switch (holds.startConfirmation(order.holdId(), order.buyer())) {
                    case HoldGateway.Started started -> done(o -> o.confirmationStarted(started.total(), clock.instant()));
                    case HoldGateway.Unavailable unavailable -> done(o -> o.holdUnavailable(clock.instant()));
                };
                case CHARGE -> {
                    PaymentGateway.Charge charge = payments.charge(order.id().value(), chargeKey(order),
                            requiredAmount(order));
                    yield done(switch (charge.result()) {
                        case APPROVED -> o -> o.chargeApproved(charge.paymentId(), clock.instant());
                        case DECLINED -> o -> o.chargeDeclined(charge.paymentId(), clock.instant());
                        case PENDING -> o -> o.chargePending(charge.paymentId(), clock.instant());
                    });
                }
                case CONFIRM_HOLD -> holds.confirm(order.holdId())
                        ? done(o -> o.holdConfirmed(clock.instant()))
                        : done(o -> o.holdConfirmationRejected(clock.instant()));
                case RELEASE_HOLD -> {
                    holds.releaseForFailedPayment(order.holdId());
                    yield done(o -> o.holdReleased(clock.instant()));
                }
                case REFUND -> {
                    payments.refund(requiredPaymentId(order), chargeKey(order) + "-refund", requiredAmount(order));
                    yield done(o -> o.refunded(clock.instant()));
                }
                case AWAIT_RESULT, DONE -> throw new IllegalStateException("Passo sem ação: " + step);
            };
        } catch (HoldGatewayUnavailableException | PaymentGatewayUnavailableException e) {
            log.warn("Passo {} do pedido {} falhou; tenta de novo depois: {}", step, order.id().value(),
                    e.getMessage());
            String error = step + ": " + e.getMessage();
            return new Outcome(o -> o.attemptFailed(error, clock.instant()), true);
        }
    }

    /** Relê o pedido, confere que ninguém o mudou desde a leitura, aplica a mudança e publica os eventos. */
    private void apply(OrderId id, long readVersion, Consumer<Order> change) {
        Order current = load(id);
        if (current.version() != readVersion) {
            throw new ConcurrentOrderUpdateException("Pedido " + id.value() + " mudou durante o passo");
        }
        change.accept(current);
        orders.save(current);
        current.pullEvents().forEach(events::publish);
    }

    private Order load(OrderId id) {
        Order order = transactions.execute(status -> orders.findById(id).orElse(null));
        if (order == null) {
            throw new NotFoundException("Pedido não encontrado: " + id.value());
        }
        return order;
    }

    /** A mesma chave em toda tentativa de cobrança deste pedido: o PSP cobra uma vez só. */
    static String chargeKey(Order order) {
        return "order-" + order.id().value();
    }

    private static Money requiredAmount(Order order) {
        var amount = order.amount();
        if (amount == null) {
            throw new IllegalStateException("Pedido sem valor no passo " + order.step());
        }
        return amount;
    }

    private static String requiredPaymentId(Order order) {
        String paymentId = order.paymentId();
        if (paymentId == null) {
            throw new IllegalStateException("Pedido sem pagamento no passo " + order.step());
        }
        return paymentId;
    }

    private static Outcome done(Consumer<Order> change) {
        return new Outcome(change, false);
    }

    /** A mudança a aplicar e se o passo falhou (e a saga deve parar até a próxima tentativa). */
    private record Outcome(Consumer<Order> change, boolean failed) {
    }
}
