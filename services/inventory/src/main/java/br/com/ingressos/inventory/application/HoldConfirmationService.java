package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.HoldAwaitingConfirmation;
import br.com.ingressos.inventory.domain.HoldConfirmed;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.HoldReleased;
import br.com.ingressos.inventory.domain.HoldStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Os passos da saga do pagamento do lado do Inventário (ADR 3), chamados pelo Checkout: iniciar a
 * confirmação, confirmar e liberar.
 *
 * <p><b>Repetir é seguro.</b> O Checkout tenta de novo quando uma chamada falha ou demora, e cada
 * comando, repetido, devolve o mesmo resultado sem mudar nada outra vez. A idempotência vem do próprio
 * estado: confirmar uma reserva já confirmada só devolve a reserva.
 *
 * <p><b>Corridas.</b> Confirmar, liberar e expirar podem acontecer ao mesmo tempo (o webhook aprova no
 * instante em que o prazo longo vence). Cada transição é um {@code UPDATE} condicional ao estado e ao
 * prazo, então só uma muda a linha. Quem perde relê a reserva e responde pelo estado que encontrou.
 */
@Service
@Transactional
public class HoldConfirmationService {

    private final Holds holds;
    private final SeatReservations reservations;
    private final InventoryEventPublisher events;
    private final Clock clock;
    private final Duration confirmationDuration;

    public HoldConfirmationService(Holds holds, SeatReservations reservations, InventoryEventPublisher events,
            Clock clock, @Value("${inventory.hold.confirmation-duration}") Duration confirmationDuration) {
        this.holds = holds;
        this.reservations = reservations;
        this.events = events;
        this.clock = clock;
        this.confirmationDuration = confirmationDuration;
    }

    /**
     * O comprador pediu para pagar: a reserva deixa de vencer no prazo normal e passa a vencer no prazo
     * longo, para o pagamento ter tempo de se resolver.
     *
     * @throws HoldNotFoundException se a reserva não existe ou é de outro comprador
     * @throws HoldNotActiveException se ela já terminou ou o prazo normal já passou
     */
    public Hold startConfirmation(HoldId holdId, BuyerId buyer) {
        Hold hold = load(holdId);
        if (!hold.buyer().equals(buyer)) {
            throw new HoldNotFoundException("Reserva não encontrada");
        }
        if (Set.of(HoldStatus.AWAITING_CONFIRMATION, HoldStatus.CONFIRMED).contains(hold.status())) {
            return hold;
        }
        Instant now = clock.instant();
        Instant deadline = now.plus(confirmationDuration);
        if (hold.status() == HoldStatus.ACTIVE && reservations.startConfirmation(holdId, now, deadline)) {
            events.publish(new HoldAwaitingConfirmation(holdId, hold.request().eventDayId(), deadline));
            return load(holdId);
        }
        return reloadAccepting(holdId, "iniciar a confirmação",
                Set.of(HoldStatus.AWAITING_CONFIRMATION, HoldStatus.CONFIRMED));
    }

    /**
     * O pagamento foi aprovado: os assentos viram venda.
     *
     * @throws HoldNotActiveException se a reserva não está aguardando confirmação ou o prazo longo já
     *     passou; o Checkout, então, estorna o pagamento
     */
    public Hold confirm(HoldId holdId) {
        Hold hold = load(holdId);
        if (hold.status() == HoldStatus.CONFIRMED) {
            return hold;
        }
        if (hold.status() == HoldStatus.AWAITING_CONFIRMATION && reservations.confirm(holdId, clock.instant())) {
            Hold confirmed = load(holdId);
            events.publish(HoldConfirmed.of(confirmed));
            return confirmed;
        }
        return reloadAccepting(holdId, "confirmar", Set.of(HoldStatus.CONFIRMED));
    }

    /**
     * O pagamento falhou: a reserva é liberada e os assentos voltam ao estoque. Liberar uma reserva que
     * já terminou (liberada ou expirada) não faz nada.
     *
     * @throws HoldNotActiveException se a reserva já foi confirmada: venda feita não se desfaz por aqui
     */
    public Hold releaseForFailedPayment(HoldId holdId) {
        Hold hold = load(holdId);
        if (Set.of(HoldStatus.RELEASED, HoldStatus.EXPIRED).contains(hold.status())) {
            return hold;
        }
        if (hold.status() != HoldStatus.CONFIRMED && reservations.releaseForCheckout(holdId)) {
            events.publish(new HoldReleased(holdId, hold.request().eventDayId(), HoldReleased.Reason.PAYMENT_FAILED));
            return load(holdId);
        }
        return reloadAccepting(holdId, "liberar", Set.of(HoldStatus.RELEASED, HoldStatus.EXPIRED));
    }

    /**
     * A transição não aconteceu: o estado não permitia, ou outra transação mudou a reserva antes.
     * Relê: se ela já está num estado que atende ao comando (a mesma transição feita por outra chamada),
     * devolve; senão, recusa com o estado atual.
     */
    private Hold reloadAccepting(HoldId holdId, String action, Set<HoldStatus> accepted) {
        Hold current = load(holdId);
        if (accepted.contains(current.status())) {
            return current;
        }
        boolean stillOpen = current.status() == HoldStatus.ACTIVE
                || current.status() == HoldStatus.AWAITING_CONFIRMATION;
        throw new HoldNotActiveException("Não é possível " + action + " a reserva: está " + current.status()
                + (stillOpen ? " com o prazo vencido" : ""), current.status());
    }

    private Hold load(HoldId holdId) {
        return holds.find(holdId).orElseThrow(() -> new HoldNotFoundException("Reserva não encontrada"));
    }
}
