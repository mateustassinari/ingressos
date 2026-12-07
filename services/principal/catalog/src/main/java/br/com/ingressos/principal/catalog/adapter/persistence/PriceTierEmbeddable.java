package br.com.ingressos.principal.catalog.adapter.persistence;

import br.com.ingressos.principal.catalog.domain.PriceTier;
import br.com.ingressos.shared.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Instant;

@Embeddable
class PriceTierEmbeddable {

    private String name;

    /** Dinheiro em centavos, como no domínio: nada de ponto flutuante no banco. */
    @Column(name = "price_cents")
    private long priceCents;

    @Column(name = "max_quantity")
    private Integer maxQuantity;

    @Column(name = "available_until")
    private Instant availableUntil;

    protected PriceTierEmbeddable() {
    }

    static PriceTierEmbeddable from(PriceTier tier) {
        var embeddable = new PriceTierEmbeddable();
        embeddable.name = tier.name();
        embeddable.priceCents = tier.price().cents();
        embeddable.maxQuantity = tier.maxQuantity();
        embeddable.availableUntil = tier.availableUntil();
        return embeddable;
    }

    PriceTier toDomain() {
        return new PriceTier(name, Money.ofCents(priceCents), maxQuantity, availableUntil);
    }
}
