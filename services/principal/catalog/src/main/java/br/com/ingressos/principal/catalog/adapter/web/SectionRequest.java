package br.com.ingressos.principal.catalog.adapter.web;

import br.com.ingressos.principal.catalog.domain.PriceTier;
import br.com.ingressos.principal.catalog.domain.SeatMap;
import br.com.ingressos.principal.catalog.domain.SeatRow;
import br.com.ingressos.principal.catalog.domain.Section;
import br.com.ingressos.principal.catalog.domain.SectionMode;
import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Setor a adicionar. Pista informa {@code capacity}; numerado informa {@code seatRows}
 * e a capacidade vem do mapa.
 */
record SectionRequest(
        @NotBlank String name,
        @NotNull SectionMode mode,
        @Nullable Integer capacity,
        @Nullable List<@Valid SeatRowRequest> seatRows,
        @NotEmpty List<@Valid PriceTierRequest> priceTiers) {

    record SeatRowRequest(@NotBlank String label, int seats) {
    }

    /** @param price em reais, com ponto decimal: "150.00" */
    record PriceTierRequest(@NotBlank String name, @NotBlank String price, @Nullable Integer maxQuantity,
            @Nullable Instant availableUntil) {
    }

    Section toDomain() {
        List<PriceTier> tiers = priceTiers.stream()
                .map(t -> new PriceTier(t.name(), Money.of(t.price()), t.maxQuantity(), t.availableUntil()))
                .toList();
        return switch (mode) {
            case GENERAL_ADMISSION -> {
                if (capacity == null || seatRows != null) {
                    throw new DomainRuleViolation("Setor de pista informa a capacidade, sem fileiras");
                }
                yield Section.generalAdmission(name, capacity, tiers);
            }
            case RESERVED_SEATING -> {
                if (seatRows == null || capacity != null) {
                    throw new DomainRuleViolation("Setor numerado informa as fileiras; a capacidade vem do mapa");
                }
                var map = new SeatMap(seatRows.stream().map(r -> new SeatRow(r.label(), r.seats())).toList());
                yield Section.reservedSeating(name, map, tiers);
            }
        };
    }
}
