package br.com.ingressos.demo.adapter.http;

import br.com.ingressos.demo.application.Inventory;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Uma instalação do Inventário. Cada reserva é de um comprador novo, com o token da {@link SimulatedQueue} e uma
 * Idempotency-Key nova.
 */
public class HttpInventory implements Inventory {

    private final RestClient inventory;
    private final SimulatedQueue queue;

    public HttpInventory(RestClient inventory, SimulatedQueue queue) {
        this.inventory = inventory;
        this.queue = queue;
    }

    /** 201 é aceita; 409 (assentos tomados) é recusa. Rede, 5xx e os outros erros sobem como exceção. */
    @Override
    public Optional<Hold> reserve(UUID eventDayId, String section, List<String> seats) {
        UUID buyer = UUID.randomUUID();
        try {
            HoldBody hold = inventory.post().uri("/event-days/{id}/holds", eventDayId)
                    .header("X-Admission-Token", queue.admit(buyer, eventDayId))
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .body(Map.of("section", section, "seats", seats))
                    .retrieve()
                    .body(HoldBody.class);
            if (hold == null) {
                throw new IllegalStateException("O Inventário respondeu sem a reserva");
            }
            return Optional.of(new Hold(hold.holdId(), buyer, hold.expiresAt()));
        } catch (HttpClientErrorException.Conflict e) {
            return Optional.empty();
        }
    }

    @Override
    public void pay(Hold hold) {
        inventory.post().uri("/internal/holds/{id}/confirmation-start", hold.id())
                .body(Map.of("buyerId", hold.buyer()))
                .retrieve().toBodilessEntity();
        inventory.post().uri("/internal/holds/{id}/confirmation", hold.id()).retrieve().toBodilessEntity();
    }

    @Override
    public Optional<String> seatMap(UUID eventDayId) {
        try {
            return Optional.ofNullable(inventory.get().uri("/event-days/{id}/seat-map", eventDayId)
                    .retrieve()
                    .body(String.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record HoldBody(UUID holdId, Instant expiresAt) {
    }
}
