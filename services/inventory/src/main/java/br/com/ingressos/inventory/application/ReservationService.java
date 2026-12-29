package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.HoldCreated;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.HoldReleased;
import br.com.ingressos.inventory.domain.HoldStatus;
import br.com.ingressos.inventory.domain.PriceLadder;
import br.com.ingressos.inventory.domain.PriceTierAdvanced;
import br.com.ingressos.inventory.domain.PurchaseLimit;
import br.com.ingressos.inventory.domain.PurchaseLimitExceededException;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.inventory.domain.StandingRequest;
import br.com.ingressos.inventory.domain.TicketRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reservar e liberar assentos e vagas de pista: o caminho quente do pico. O comprador chega direto, sem passar pelo principal, com o
 * token da fila já conferido.
 */
@Service
public class ReservationService {

    private final SeatReservations reservations;
    private final StandingReservations standing;
    private final IdempotencyKeys idempotencyKeys;
    private final Holds holds;
    private final BuyerSeats buyerSeats;
    private final PurchaseLimit limit;
    private final InventoryEventPublisher events;
    private final Clock clock;
    private final Duration holdDuration;

    public ReservationService(SeatReservations reservations, StandingReservations standing,
            IdempotencyKeys idempotencyKeys, Holds holds, BuyerSeats buyerSeats, PurchaseLimit limit,
            InventoryEventPublisher events, Clock clock,
            @Value("${inventory.hold.duration}") Duration holdDuration) {
        this.reservations = reservations;
        this.standing = standing;
        this.idempotencyKeys = idempotencyKeys;
        this.holds = holds;
        this.buyerSeats = buyerSeats;
        this.limit = limit;
        this.events = events;
        this.clock = clock;
        this.holdDuration = holdDuration;
    }

    /**
     * Uma transação por pedido. Se nenhum lugar for obtido, a exceção desfaz tudo, inclusive o
     * registro da Idempotency-Key: uma nova tentativa com a mesma chave tenta reservar de novo.
     *
     * <p>Se a chave já foi usada com o mesmo pedido, devolve a reserva que ela gerou, sem reservar
     * de novo. É o caso do app que não recebeu a resposta (timeout) e repetiu o pedido: sem isso, a
     * repetição encontraria os assentos ocupados pela primeira tentativa e diria "indisponível".
     *
     * @throws InvalidAdmissionTokenException se o comprador foi chamado para outra sessão
     * @throws PurchaseLimitExceededException se o pedido passa do limite de ingressos da conta
     */
    @Transactional
    public Reservation reserve(Admission admission, IdempotencyKey key, TicketRequest request) {
        if (!admission.eventDayId().equals(request.eventDayId())) {
            throw new InvalidAdmissionTokenException("O token da fila é de outra sessão");
        }
        BuyerId buyer = admission.buyer();
        String fingerprint = fingerprint(request);
        Instant now = clock.instant();

        Optional<IdempotencyKeys.Claim> previous = idempotencyKeys.claim(buyer, key, fingerprint, now);
        if (previous.isPresent()) {
            return replay(previous.get(), fingerprint);
        }

        // Depois da repetição: quem já está no limite ainda recebe de volta a reserva que tem.
        limit.check(buyerSeats.countForUpdate(buyer, request.eventDayId()), request.quantity());

        HoldId holdId = HoldId.random();
        Instant expiresAt = now.plus(holdDuration);
        Taken taken = switch (request) {
            case SeatRequest seats -> takeSeats(holdId, buyer, seats, expiresAt);
            case StandingRequest places -> takeStanding(holdId, buyer, places, expiresAt);
        };
        idempotencyKeys.attach(buyer, key, holdId);

        Hold hold = taken.hold();
        events.publish(HoldCreated.of(hold));
        // Na mesma transação: a virada só existe se a reserva que a causou foi gravada.
        for (PriceLadder.Advance advance : taken.advances()) {
            events.publish(new PriceTierAdvanced(request.eventDayId(), request.section(), advance.fromTier(),
                    advance.toTier(), advance.newPrice()));
        }
        return new Reservation(hold, false);
    }

    private Taken takeSeats(HoldId holdId, BuyerId buyer, SeatRequest request, Instant expiresAt) {
        SeatReservations.Outcome outcome = reservations.reserve(holdId, buyer, request, expiresAt);
        if (outcome.seats().isEmpty()) {
            throw new NoSeatAvailableException("Nenhum dos assentos pedidos está livre");
        }
        return new Taken(new Hold(holdId, buyer, request, outcome.seats(), expiresAt, HoldStatus.ACTIVE),
                outcome.advances());
    }

    private Taken takeStanding(HoldId holdId, BuyerId buyer, StandingRequest request, Instant expiresAt) {
        StandingReservations.Outcome outcome = standing.reserve(holdId, buyer, request, expiresAt);
        if (outcome.prices().isEmpty()) {
            throw new NoSeatAvailableException("Não há vagas livres no setor " + request.section());
        }
        return new Taken(Hold.standing(holdId, buyer, request, outcome.prices(), expiresAt, HoldStatus.ACTIVE),
                outcome.advances());
    }

    /** A reserva feita e as viradas de lote que ela causou. */
    private record Taken(Hold hold, List<PriceLadder.Advance> advances) {
    }

    /**
     * O comprador desiste: os assentos voltam ao estoque na hora (ADR 2). Repetir é inofensivo,
     * e liberar uma reserva que já expirou também. Com o pagamento em andamento, não: quem decide o
     * destino da reserva, a partir daí, é o Checkout. A reserva de outra sessão responde como inexistente.
     */
    @Transactional
    public void release(Admission admission, HoldId holdId) {
        Hold hold = holds.find(holdId)
                .filter(found -> found.request().eventDayId().equals(admission.eventDayId()))
                .orElseThrow(() -> new HoldNotFoundException("Reserva não encontrada"));
        switch (reservations.release(holdId, admission.buyer())) {
            case RELEASED -> {
                events.publish(new HoldReleased(holdId, hold.request().eventDayId(),
                        HoldReleased.Reason.BUYER_GAVE_UP));
            }
            case ALREADY_ENDED -> {
                // Já liberada ou expirada: nada a fazer.
            }
            case IN_CHECKOUT -> throw new HoldNotReleasableException(
                    "O pagamento desta reserva está em andamento ou já foi confirmado");
            case NOT_FOUND -> throw new HoldNotFoundException("Reserva não encontrada");
        }
    }

    private Reservation replay(IdempotencyKeys.Claim previous, String fingerprint) {
        if (!previous.fingerprint().equals(fingerprint)) {
            throw new IdempotencyKeyReusedException(
                    "Esta Idempotency-Key já foi usada com outro pedido; gere uma chave nova para um pedido novo");
        }
        HoldId holdId = previous.holdId();
        if (holdId == null) {
            throw new IllegalStateException("Idempotency-Key gravada sem reserva");
        }
        Hold hold = holds.find(holdId)
                .orElseThrow(() -> new IllegalStateException("Idempotency-Key aponta para reserva inexistente"));
        return new Reservation(hold, true);
    }

    /** SHA-256 do pedido: sessão, setor e assentos em ordem, ou a quantidade na pista. Mesmo pedido, mesmo hash. */
    static String fingerprint(TicketRequest request) {
        String tickets = switch (request) {
            case SeatRequest asked ->
                    asked.seats().stream().sorted().map(SeatLabel::toString).collect(Collectors.joining(","));
            case StandingRequest asked -> "standing:" + asked.quantity();
        };
        String canonical = request.eventDayId().value() + "|" + request.section() + "|" + tickets;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Toda JVM tem SHA-256", e);
        }
    }

    /** A reserva e se ela veio de uma repetição com a mesma Idempotency-Key. */
    public record Reservation(Hold hold, boolean replayed) {
    }
}
