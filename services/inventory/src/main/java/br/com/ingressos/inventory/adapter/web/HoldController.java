package br.com.ingressos.inventory.adapter.web;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.AdmissionTokenVerifier;
import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import br.com.ingressos.inventory.domain.StandingRequest;
import br.com.ingressos.inventory.domain.TicketRequest;
import br.com.ingressos.ratelimit.RateLimit;
import br.com.ingressos.ratelimit.RateLimiter;
import br.com.ingressos.telemetry.TraceTags;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reserva de assentos. O comprador vem do token da fila (cabeçalho), nunca do corpo. O token é conferido aqui, antes da
 * transação: um token inventado não chega a ocupar uma conexão do banco.
 */
@RestController
class HoldController {

    static final String TOKEN_HEADER = "X-Admission-Token";
    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    /** Presente na resposta quando ela veio de uma repetição com a mesma Idempotency-Key. */
    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final AdmissionTokenVerifier tokens;
    private final ReservationService reservations;
    private final RateLimiter limiter;
    private final RateLimit accountLimit;

    HoldController(AdmissionTokenVerifier tokens, ReservationService reservations, RateLimiter limiter,
            RateLimit accountLimit) {
        this.tokens = tokens;
        this.limiter = limiter;
        this.accountLimit = accountLimit;
        this.reservations = reservations;
    }

    /**
     * Reserva. A {@code Idempotency-Key} é obrigatória: no pico, o app repete o pedido quando a
     * resposta demora, e a repetição precisa devolver a mesma reserva.
     */
    @PostMapping("/event-days/{eventDayId}/holds")
    ResponseEntity<HoldResponse> reserve(@PathVariable UUID eventDayId,
            @RequestHeader(name = TOKEN_HEADER, required = false) @Nullable String token,
            @RequestHeader(name = IDEMPOTENCY_HEADER) String idempotencyKey,
            @Valid @RequestBody HoldRequest body) {
        Admission admission = admission(token);
        var reservation = reservations.reserve(admission, new IdempotencyKey(idempotencyKey),
                body.toDomain(new EventDayId(eventDayId)));
        Hold hold = reservation.hold();
        TraceTags.hold(hold.id().value());
        var response = ResponseEntity.created(URI.create("/holds/" + hold.id().value()));
        if (reservation.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(HoldResponse.from(hold));
    }

    /** O comprador desiste da reserva; os assentos voltam ao estoque na hora. Repetir é inofensivo. */
    @DeleteMapping("/holds/{holdId}")
    ResponseEntity<Void> release(@PathVariable UUID holdId,
            @RequestHeader(name = TOKEN_HEADER, required = false) @Nullable String token) {
        TraceTags.hold(holdId);
        reservations.release(admission(token), new HoldId(holdId));
        return ResponseEntity.noContent().build();
    }

    /** Confere o token e conta o pedido: sem limite, reservar e desistir sem parar serviria para espiar o mapa. */
    private Admission admission(@Nullable String token) {
        Admission admission = tokens.verify(token == null ? "" : token);
        limiter.count(accountLimit, admission.buyer().value().toString());
        return admission;
    }

    /** No setor numerado, {@code seats}; na pista, {@code quantity}. Um dos dois, nunca os dois. */
    record HoldRequest(@NotBlank String section, @Nullable List<String> seats, @Nullable Integer quantity) {

        @AssertTrue(message = "Informe os assentos, no setor numerado, ou a quantidade, na pista")
        boolean isSeatsOrQuantity() {
            return (seats != null && !seats.isEmpty()) != (quantity != null);
        }

        TicketRequest toDomain(EventDayId eventDay) {
            if (quantity != null) {
                return new StandingRequest(eventDay, section, quantity);
            }
            List<String> chosen = seats == null ? List.of() : seats;
            return new SeatRequest(eventDay, section, chosen.stream().map(SeatLabel::parse).toList());
        }
    }

    /**
     * {@code partial} avisa que nem todos os pedidos vieram: o comprador decide se segue ou libera.
     * {@code prices}: o preço de cada ingresso obtido, pelo lote em que ele foi pego; na pista, sem assento.
     * {@code requestedQuantity} e {@code obtainedQuantity} valem para os dois tipos de setor.
     */
    record HoldResponse(UUID holdId, String section, List<String> requested, List<String> obtained,
            int requestedQuantity, int obtainedQuantity, boolean partial, List<SeatPrice> prices, String total, Instant expiresAt, String status) {

        static HoldResponse from(Hold hold) {
            return new HoldResponse(hold.id().value(), hold.request().section(),
                    hold.requestedSeats().stream().map(SeatLabel::toString).toList(),
                    hold.obtained().stream().map(SeatLabel::toString).toList(),
                    hold.request().quantity(), hold.quantity(), hold.isPartial(),
                    Stream.concat(
                            hold.seats().stream().map(s -> new SeatPrice(s.seat().toString(), s.price().toPlainString())),
                            hold.standing().stream().map(price -> new SeatPrice(null, price.toPlainString()))).toList(),
                    hold.total().toPlainString(),
                    hold.expiresAt(), hold.status().name());
        }
    }

    record SeatPrice(@Nullable String seat, String price) {
    }
}
