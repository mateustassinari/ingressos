package br.com.ingressos.inventory.adapter.web;

import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Reserva de assentos. O comprador vem do token da fila (cabeçalho), nunca do corpo. */
@RestController
class HoldController {

    static final String TOKEN_HEADER = "X-Admission-Token";

    private final ReservationService reservations;

    HoldController(ReservationService reservations) {
        this.reservations = reservations;
    }

    @PostMapping("/event-days/{eventDayId}/holds")
    ResponseEntity<HoldResponse> reserve(@PathVariable UUID eventDayId,
            @RequestHeader(name = TOKEN_HEADER, required = false) @Nullable String token,
            @Valid @RequestBody HoldRequest body) {
        var request = new SeatRequest(new EventDayId(eventDayId), body.section(),
                body.seats().stream().map(SeatLabel::parse).toList());
        Hold hold = reservations.reserve(token == null ? "" : token, request);
        return ResponseEntity.created(URI.create("/holds/" + hold.id().value())).body(HoldResponse.from(hold));
    }

    record HoldRequest(@NotBlank String section, @NotEmpty List<String> seats) {
    }

    /** {@code partial} avisa que nem todos os pedidos vieram: o comprador decide se segue ou libera. */
    record HoldResponse(UUID holdId, String section, List<String> requested, List<String> obtained,
            boolean partial, String lockedPrice, String total, Instant expiresAt) {

        static HoldResponse from(Hold hold) {
            return new HoldResponse(hold.id().value(), hold.request().section(),
                    hold.request().seats().stream().map(SeatLabel::toString).toList(),
                    hold.obtained().stream().map(SeatLabel::toString).toList(),
                    hold.isPartial(), hold.lockedPrice().toPlainString(), hold.total().toPlainString(),
                    hold.expiresAt());
        }
    }
}
