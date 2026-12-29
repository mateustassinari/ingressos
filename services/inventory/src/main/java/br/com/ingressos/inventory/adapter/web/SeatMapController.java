package br.com.ingressos.inventory.adapter.web;

import br.com.ingressos.inventory.application.EventDayNotFoundException;
import br.com.ingressos.inventory.application.SeatMap;
import br.com.ingressos.inventory.application.SeatMaps;
import br.com.ingressos.inventory.domain.EventDayId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mapa de assentos de uma sessão, para acompanhar a venda: o estado de cada assento, quantas reservas
 * valendo cada um tem e em que lote está cada setor.
 */
@RestController
class SeatMapController {

    private final SeatMaps seatMaps;

    SeatMapController(SeatMaps seatMaps) {
        this.seatMaps = seatMaps;
    }

    @GetMapping("/event-days/{eventDayId}/seat-map")
    SeatMapResponse seatMap(@PathVariable UUID eventDayId) {
        var id = new EventDayId(eventDayId);
        return seatMaps.find(id).map(SeatMapResponse::from).orElseThrow(() -> new EventDayNotFoundException(id));
    }

    record SeatMapResponse(UUID eventDayId, List<SectionResponse> sections) {

        static SeatMapResponse from(SeatMap map) {
            return new SeatMapResponse(map.eventDayId().value(),
                    map.sections().stream().map(SectionResponse::from).toList());
        }
    }

    /**
     * {@code available}: quantas vagas livres, também na pista, onde {@code seats} vem vazia.
     * {@code currentTier}: o nome do lote vigente. {@code remainingInTier}: quantas vagas ainda restam nele;
     * nulo quando o lote não tem limite.
     */
    record SectionResponse(String name, String mode, int capacity, int available, String currentTier,
            @Nullable Integer remainingInTier, List<TierResponse> tiers, List<SeatResponse> seats) {

        static SectionResponse from(SeatMap.Section section) {
            var tiers = new ArrayList<TierResponse>();
            for (int i = 0; i < section.tiers().size(); i++) {
                SeatMap.Tier tier = section.tiers().get(i);
                String status = i < section.currentTier() ? "CLOSED" : i == section.currentTier() ? "CURRENT" : "UPCOMING";
                tiers.add(new TierResponse(tier.name(), tier.price().toPlainString(), tier.maxQuantity(), tier.availableUntil(), status));
            }
            SeatMap.Tier current = section.tiers().get(section.currentTier());
            Integer remaining = current.maxQuantity() == null ? null : current.maxQuantity() - section.takenInTier();
            return new SectionResponse(section.name(), section.mode(), section.capacity(), section.available(), current.name(), remaining,
                    tiers, section.seats().stream().map(SeatResponse::from).toList());
        }
    }

    /** {@code status}: CLOSED (esgotado ou encerrado pela data, não volta), CURRENT (vigente) ou UPCOMING. */
    record TierResponse(String name, String price, @Nullable Integer maxQuantity, @Nullable Instant availableUntil,
            String status) {
    }

    record SeatResponse(String seat, String status, int activeHolds, boolean returned) {

        static SeatResponse from(SeatMap.Seat seat) {
            return new SeatResponse(seat.label().toString(), seat.status(), seat.activeHolds(), seat.returned());
        }
    }
}
