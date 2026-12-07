package br.com.ingressos.principal.catalog.adapter.persistence;

import br.com.ingressos.principal.catalog.domain.SeatRow;
import jakarta.persistence.Embeddable;

@Embeddable
class SeatRowEmbeddable {

    private String label;

    private int seats;

    protected SeatRowEmbeddable() {
    }

    static SeatRowEmbeddable from(SeatRow row) {
        var embeddable = new SeatRowEmbeddable();
        embeddable.label = row.label();
        embeddable.seats = row.seats();
        return embeddable;
    }

    SeatRow toDomain() {
        return new SeatRow(label, seats);
    }
}
