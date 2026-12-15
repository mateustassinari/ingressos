package br.com.ingressos.inventory.adapter.events;

import br.com.ingressos.inventory.domain.HoldAwaitingConfirmation;
import br.com.ingressos.inventory.domain.HoldConfirmed;
import br.com.ingressos.inventory.domain.HoldCreated;
import br.com.ingressos.inventory.domain.HoldExpired;
import br.com.ingressos.inventory.domain.HoldReleased;
import br.com.ingressos.inventory.domain.PriceTierAdvanced;
import br.com.ingressos.inventory.domain.SeatLabel;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * O JSON de cada evento do Inventário (a versão está no nome de cada record). São contratos com outros serviços, separados do
 * domínio de propósito: o domínio pode mudar sem quebrar quem consome. Assentos vão como texto
 * ({@code "F12"}) e dinheiro em centavos.
 */
final class InventoryMessages {

    private InventoryMessages() {
    }

    /**
     * Versão 2: cada assento obtido leva o próprio preço (a reserva que atravessa a virada do lote paga
     * cada um pelo lote dele). A versão 1 tinha um preço só para a reserva inteira.
     */
    record HoldCreatedV2(UUID holdId, UUID buyerId, UUID eventDayId, String section, List<String> requested,
            List<PricedSeatV2> obtained, long totalCents, Instant expiresAt) {

        static HoldCreatedV2 of(HoldCreated e) {
            return new HoldCreatedV2(e.holdId().value(), e.buyer().value(), e.eventDayId().value(), e.section(),
                    labels(e.requested()),
                    e.obtained().stream().map(s -> new PricedSeatV2(s.seat().toString(), s.price().cents())).toList(),
                    e.total().cents(), e.expiresAt());
        }
    }

    record PricedSeatV2(String seat, long priceCents) {
    }

    record PriceTierAdvancedV1(UUID eventDayId, String section, String fromTier, String toTier, long newPriceCents) {

        static PriceTierAdvancedV1 of(PriceTierAdvanced e) {
            return new PriceTierAdvancedV1(e.eventDayId().value(), e.section(), e.fromTier(), e.toTier(),
                    e.newPrice().cents());
        }
    }

    record HoldAwaitingConfirmationV1(UUID holdId, UUID eventDayId, Instant deadline) {

        static HoldAwaitingConfirmationV1 of(HoldAwaitingConfirmation e) {
            return new HoldAwaitingConfirmationV1(e.holdId().value(), e.eventDayId().value(), e.deadline());
        }
    }

    record HoldConfirmedV1(UUID holdId, UUID eventDayId, UUID buyerId, String section, List<String> seats,
            long totalCents) {

        static HoldConfirmedV1 of(HoldConfirmed e) {
            return new HoldConfirmedV1(e.holdId().value(), e.eventDayId().value(), e.buyer().value(), e.section(),
                    labels(e.seats()), e.total().cents());
        }
    }

    record HoldReleasedV1(UUID holdId, UUID eventDayId, String reason) {

        static HoldReleasedV1 of(HoldReleased e) {
            return new HoldReleasedV1(e.holdId().value(), e.eventDayId().value(), e.reason().name());
        }
    }

    record HoldExpiredV1(UUID holdId, UUID eventDayId) {

        static HoldExpiredV1 of(HoldExpired e) {
            return new HoldExpiredV1(e.holdId().value(), e.eventDayId().value());
        }
    }

    private static List<String> labels(List<SeatLabel> seats) {
        return seats.stream().map(SeatLabel::toString).toList();
    }
}
