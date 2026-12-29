package br.com.ingressos.queue.adapter.web;

import br.com.ingressos.queue.application.WaitingRoomService;
import br.com.ingressos.queue.application.WaitingRoomService.Admission;
import br.com.ingressos.queue.application.WaitingRoomService.Entry;
import br.com.ingressos.queue.application.WaitingRoomService.Place;
import br.com.ingressos.queue.application.WaitingRoomService.Room;
import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.ratelimit.RateLimit;
import br.com.ingressos.ratelimit.RateLimiter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A sala de espera de uma sessão. O lugar é da conta logada: o id vem do token de login. */
@RestController
class WaitingRoomController {

    private final WaitingRoomService waitingRooms;
    private final RateLimiter limiter;
    private final RateLimit accountLimit;

    WaitingRoomController(WaitingRoomService waitingRooms, RateLimiter limiter, RateLimit accountLimit) {
        this.waitingRooms = waitingRooms;
        this.limiter = limiter;
        this.accountLimit = accountLimit;
    }

    /** Aberta a todos: a página mostra a contagem regressiva antes do login. */
    @GetMapping("/event-days/{id}/waiting-room")
    RoomResponse room(@PathVariable UUID id) {
        Room room = waitingRooms.describe(new EventDayId(id));
        return new RoomResponse(room.open(), room.soldOut(), room.room().opensAt(), room.room().salesOpenAt(), room.serverTime());
    }

    /**
     * Entra na fila (201) ou volta para o próprio lugar (200). Repetir não faz perder nem ganhar lugar. Se
     * {@code needsVerification} vier verdadeiro, a página refaz a verificação e chama de novo.
     */
    @PostMapping("/event-days/{id}/queue-position")
    ResponseEntity<PlaceResponse> enter(Principal login, @PathVariable UUID id, @Valid @RequestBody EnterRequest body) {
        Entry entry = waitingRooms.enter(new EventDayId(id), account(login), body.verificationToken());
        return ResponseEntity.status(entry.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(PlaceResponse.from(entry.place()));
    }

    @GetMapping("/event-days/{id}/queue-position")
    PlaceResponse find(Principal login, @PathVariable UUID id) {
        return PlaceResponse.from(waitingRooms.find(new EventDayId(id), account(login)));
    }

    /** O "estou aqui, quero comprar" de quem foi chamado. A resposta traz o token para reservar no Inventário. */
    @PostMapping("/event-days/{id}/queue-position/presence")
    PlaceResponse confirmPresence(Principal login, @PathVariable UUID id) {
        return PlaceResponse.from(waitingRooms.confirmPresence(new EventDayId(id), account(login)));
    }

    /** A conta logada, com o pedido já contado no limite dela. Por conta, e não por endereço: uma faculdade é um só. */
    private AccountId account(Principal login) {
        limiter.count(accountLimit, login.getName());
        return new AccountId(UUID.fromString(login.getName()));
    }

    /** O token que a página recebeu do fornecedor da verificação humana. O maior que ele emite tem 2048 letras. */
    record EnterRequest(@NotBlank @Size(max = 2048) String verificationToken) {

        @Override
        public String toString() {
            return "EnterRequest[***]";
        }
    }

    record RoomResponse(boolean open, boolean soldOut, Instant opensAt, Instant salesOpenAt, Instant serverTime) {
    }

    /**
     * @param paused a fila está parada porque o pagamento está instável: a página avisa e desliga o "estou aqui"
     * @param noTicketsNow não há vaga livre agora: a página avisa que a fila espera uma reserva não paga voltar
     * @param secondsToConfirm para a contagem regressiva de quem foi chamado, sem depender do relógio da pessoa
     * @param admissionToken o token da fila, só para quem está na vez de comprar
     * @param secondsToReserve quanto falta para ele vencer
     */
    record PlaceResponse(String status, long peopleAhead, boolean paused, boolean noTicketsNow, boolean needsVerification,
            long secondsToConfirm,
            boolean lastChance, @Nullable String dropReason, @Nullable String admissionToken, long secondsToReserve,
            long askAgainInSeconds) {

        static PlaceResponse from(Place place) {
            Admission admission = place.admission();
            return new PlaceResponse(place.status().name(), place.peopleAhead(), place.paused(), place.noTicketsNow(),
                    place.needsVerification(),
                    place.timeToConfirm().toSeconds(), place.lastChance(),
                    place.dropReason() == null ? null : place.dropReason().name(),
                    admission == null ? null : admission.token(),
                    admission == null ? 0 : admission.timeToReserve().toSeconds(), place.askAgainIn().toSeconds());
        }

        @Override
        public String toString() {
            return "PlaceResponse[status=" + status + "]";
        }
    }
}
