package br.com.ingressos.principal.catalog.adapter.persistence;

import br.com.ingressos.principal.catalog.domain.PriceTier;
import br.com.ingressos.principal.catalog.domain.SeatMap;
import br.com.ingressos.principal.catalog.domain.SeatRow;
import br.com.ingressos.principal.catalog.domain.Section;
import br.com.ingressos.principal.catalog.domain.SectionMode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

/** Setor no banco, com lotes e fileiras em tabelas filhas, na ordem em que foram definidos. */
@Entity
@Table(name = "section", schema = "catalog")
class SectionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @Enumerated(EnumType.STRING)
    private SectionMode mode;

    private int capacity;

    @ElementCollection
    @CollectionTable(name = "section_price_tier", schema = "catalog", joinColumns = @JoinColumn(name = "section_id"))
    @OrderColumn(name = "position")
    private List<PriceTierEmbeddable> priceTiers = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "section_seat_row", schema = "catalog", joinColumns = @JoinColumn(name = "section_id"))
    @OrderColumn(name = "position")
    private List<SeatRowEmbeddable> seatRows = new ArrayList<>();

    protected SectionEntity() {
    }

    static SectionEntity from(Section section) {
        var entity = new SectionEntity();
        entity.name = section.name();
        entity.mode = section.mode();
        entity.capacity = section.capacity();
        entity.priceTiers = new ArrayList<>(section.priceTiers().stream().map(PriceTierEmbeddable::from).toList());
        SeatMap map = section.seatMap();
        if (map != null) {
            entity.seatRows = new ArrayList<>(map.rows().stream().map(SeatRowEmbeddable::from).toList());
        }
        return entity;
    }

    Section toDomain() {
        List<PriceTier> tiers = priceTiers.stream().map(PriceTierEmbeddable::toDomain).toList();
        if (mode == SectionMode.RESERVED_SEATING) {
            List<SeatRow> rows = seatRows.stream().map(SeatRowEmbeddable::toDomain).toList();
            return Section.reservedSeating(name, new SeatMap(rows), tiers);
        }
        return Section.generalAdmission(name, capacity, tiers);
    }
}
