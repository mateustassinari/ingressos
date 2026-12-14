package br.com.ingressos.principal.checkout.domain;

import br.com.ingressos.shared.Money;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Pedido: a compra de uma reserva e o estado da saga que a paga (ADR 3).
 *
 * <p>Guarda dois estados: {@link OrderStatus}, o que o comprador vê, e {@link SagaStep}, o próximo
 * passo da saga. Cada método abaixo é a reação a um resultado (do Inventário ou do PSP) e só vale no
 * passo certo; fora dele, é erro de programação.
 *
 * <p><b>Versão:</b> a saga lê o pedido, chama a rede sem transação aberta e grava o resultado depois.
 * A versão lida volta junto na gravação: se outra thread avançou o pedido nesse meio-tempo, a gravação
 * é recusada e a saga relê.
 */
public final class Order {

    /** Espera máxima entre duas tentativas de um passo que falhou. */
    static final Duration MAX_BACKOFF = Duration.ofSeconds(60);

    private final OrderId id;
    private final BuyerId buyer;
    private final UUID holdId;
    private final String idempotencyKey;
    private final Instant createdAt;
    private final long version;
    private OrderStatus status;
    private SagaStep step;
    private @Nullable Money amount;
    private @Nullable String paymentId;
    private int attempts;
    private Instant nextAttemptAt;
    private @Nullable String lastError;
    private final List<CheckoutDomainEvent> events = new ArrayList<>();

    private Order(OrderId id, BuyerId buyer, UUID holdId, String idempotencyKey, Instant createdAt, long version,
            OrderStatus status, SagaStep step, @Nullable Money amount, @Nullable String paymentId, int attempts,
            Instant nextAttemptAt, @Nullable String lastError) {
        this.id = id;
        this.buyer = buyer;
        this.holdId = holdId;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
        this.version = version;
        this.status = status;
        this.step = step;
        this.amount = amount;
        this.paymentId = paymentId;
        this.attempts = attempts;
        this.nextAttemptAt = nextAttemptAt;
        this.lastError = lastError;
    }

    /** O comprador pediu para pagar a reserva. O primeiro passo pode ser feito já. */
    public static Order place(OrderId id, BuyerId buyer, UUID holdId, String idempotencyKey, Instant now) {
        return new Order(id, buyer, holdId, idempotencyKey, now, 0, OrderStatus.CREATED,
                SagaStep.START_CONFIRMATION, null, null, 0, now, null);
    }

    /** Recria um pedido gravado. */
    public static Order restore(OrderId id, BuyerId buyer, UUID holdId, String idempotencyKey, Instant createdAt,
            long version, OrderStatus status, SagaStep step, @Nullable Money amount, @Nullable String paymentId,
            int attempts, Instant nextAttemptAt, @Nullable String lastError) {
        return new Order(id, buyer, holdId, idempotencyKey, createdAt, version, status, step, amount, paymentId,
                attempts, nextAttemptAt, lastError);
    }

    // Respostas do Inventário

    /** A reserva passou para o prazo longo. O valor a cobrar é o que o Inventário travou na reserva. */
    public void confirmationStarted(Money total, Instant now) {
        require(SagaStep.START_CONFIRMATION);
        this.amount = total;
        this.status = OrderStatus.AWAITING_PAYMENT;
        moveTo(SagaStep.CHARGE, now);
    }

    /** A reserva já venceu, foi liberada ou não é deste comprador: nada foi cobrado. */
    public void holdUnavailable(Instant now) {
        require(SagaStep.START_CONFIRMATION);
        this.status = OrderStatus.NOT_PAID;
        moveTo(SagaStep.DONE, now);
    }

    /** Os assentos foram vendidos: fim da saga com sucesso. */
    public void holdConfirmed(Instant now) {
        require(SagaStep.CONFIRM_HOLD);
        this.status = OrderStatus.PAID;
        moveTo(SagaStep.DONE, now);
        events.add(new OrderPaid(id, buyer, holdId, requiredAmount(), requiredPaymentId()));
    }

    /** O pagamento foi aprovado, mas a reserva venceu antes: o dinheiro precisa voltar. */
    public void holdConfirmationRejected(Instant now) {
        require(SagaStep.CONFIRM_HOLD);
        moveTo(SagaStep.REFUND, now);
    }

    /** A reserva foi liberada depois da recusa do pagamento. */
    public void holdReleased(Instant now) {
        require(SagaStep.RELEASE_HOLD);
        this.status = OrderStatus.NOT_PAID;
        moveTo(SagaStep.DONE, now);
    }

    // Respostas do PSP

    public void chargeApproved(String paymentId, Instant now) {
        require(SagaStep.CHARGE);
        this.paymentId = paymentId;
        moveTo(SagaStep.CONFIRM_HOLD, now);
    }

    public void chargeDeclined(String paymentId, Instant now) {
        require(SagaStep.CHARGE);
        this.paymentId = paymentId;
        moveTo(SagaStep.RELEASE_HOLD, now);
    }

    /** O PSP ainda não decidiu; o resultado chega depois (webhook ou consulta). */
    public void chargePending(String paymentId, Instant now) {
        require(SagaStep.CHARGE);
        this.paymentId = paymentId;
        moveTo(SagaStep.AWAIT_RESULT, now);
    }

    /**
     * Chegou a aprovação de um pagamento que estava pendente. Se o pedido já tinha terminado sem pagamento
     * (a reserva foi liberada), a aprovação tardia vira estorno. Repetições são ignoradas.
     *
     * @return true se o pedido mudou
     */
    public boolean paymentApproved(Instant now) {
        if (step == SagaStep.AWAIT_RESULT) {
            moveTo(SagaStep.CONFIRM_HOLD, now);
            return true;
        }
        if (step == SagaStep.DONE && status == OrderStatus.NOT_PAID && paymentId != null) {
            moveTo(SagaStep.REFUND, now);
            return true;
        }
        return false;
    }

    /**
     * Chegou a recusa de um pagamento que estava pendente. Repetições e recusas fora de hora são ignoradas.
     *
     * @return true se o pedido mudou
     */
    public boolean paymentDeclined(Instant now) {
        if (step == SagaStep.AWAIT_RESULT) {
            moveTo(SagaStep.RELEASE_HOLD, now);
            return true;
        }
        return false;
    }

    /** O dinheiro voltou ao comprador. */
    public void refunded(Instant now) {
        require(SagaStep.REFUND);
        this.status = OrderStatus.NOT_PAID;
        moveTo(SagaStep.DONE, now);
        events.add(new RefundIssued(id, buyer, requiredPaymentId(), requiredAmount()));
    }

    /**
     * O passo falhou por um motivo passageiro (rede, timeout, outro serviço fora). A saga tenta de novo
     * depois de uma espera que dobra a cada falha, até {@link #MAX_BACKOFF}.
     */
    public void attemptFailed(String error, Instant now) {
        attempts++;
        lastError = error;
        nextAttemptAt = now.plus(backoff(attempts));
    }

    static Duration backoff(int attempts) {
        long seconds = 1L << Math.min(attempts - 1, 6);
        Duration wait = Duration.ofSeconds(seconds);
        return wait.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : wait;
    }

    /** Os eventos gerados desde a última chamada; a lista é esvaziada. */
    public List<CheckoutDomainEvent> pullEvents() {
        List<CheckoutDomainEvent> pulled = List.copyOf(events);
        events.clear();
        return pulled;
    }

    private void moveTo(SagaStep next, Instant now) {
        this.step = next;
        this.attempts = 0;
        this.lastError = null;
        this.nextAttemptAt = now;
    }

    private void require(SagaStep expected) {
        if (step != expected) {
            throw new IllegalStateException("Pedido " + id.value() + " está no passo " + step + ", não em " + expected);
        }
    }

    private Money requiredAmount() {
        if (amount == null) {
            throw new IllegalStateException("Pedido " + id.value() + " sem valor");
        }
        return amount;
    }

    private String requiredPaymentId() {
        if (paymentId == null) {
            throw new IllegalStateException("Pedido " + id.value() + " sem pagamento");
        }
        return paymentId;
    }

    public OrderId id() {
        return id;
    }

    public BuyerId buyer() {
        return buyer;
    }

    public UUID holdId() {
        return holdId;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public long version() {
        return version;
    }

    public OrderStatus status() {
        return status;
    }

    public SagaStep step() {
        return step;
    }

    public @Nullable Money amount() {
        return amount;
    }

    public @Nullable String paymentId() {
        return paymentId;
    }

    public int attempts() {
        return attempts;
    }

    public Instant nextAttemptAt() {
        return nextAttemptAt;
    }

    public @Nullable String lastError() {
        return lastError;
    }
}
