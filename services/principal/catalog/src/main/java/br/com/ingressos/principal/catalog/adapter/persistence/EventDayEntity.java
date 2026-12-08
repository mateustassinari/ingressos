package br.com.ingressos.principal.catalog.adapter.persistence;

import br.com.ingressos.principal.catalog.domain.EventDay;
import br.com.ingressos.principal.catalog.domain.EventDayId;
import br.com.ingressos.principal.catalog.domain.EventDayStatus;
import br.com.ingressos.principal.catalog.domain.EventId;
import br.com.ingressos.principal.catalog.domain.SaleSchedule;
import br.com.ingressos.principal.catalog.domain.Section;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "event_day", schema = "catalog")
class EventDayEntity {

    @Id
    private UUID id;

    @Column(name = "event_id")
    private UUID eventId;

    @Column(name = "starts_at")
    private Instant startsAt;

    @Enumerated(EnumType.STRING)
    private EventDayStatus status;

    @Column(name = "waiting_room_opens_at")
    private Instant waitingRoomOpensAt;

    @Column(name = "sales_open_at")
    private Instant salesOpenAt;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "event_day_id", nullable = false)
    @OrderColumn(name = "position")
    private List<SectionEntity> sections = new ArrayList<>();

    @Version
    private long version;

    protected EventDayEntity() {
    }

    EventDayEntity(UUID id) {
        this.id = id;
    }

    /**
     * Leva o estado do agregado para a entidade. Setores são valores imutáveis: os que continuam
     * iguais ficam como estão, os novos entram e os removidos saem. Não apagar e recriar tudo evita
     * reescrever linhas à toa e esbarrar no índice único de nome do setor.
     */
    void copyFrom(EventDay eventDay) {
        this.eventId = eventDay.eventId().value();
        this.startsAt = eventDay.startsAt();
        this.status = eventDay.status();
        SaleSchedule schedule = eventDay.schedule();
        this.waitingRoomOpensAt = schedule == null ? null : schedule.waitingRoomOpensAt();
        this.salesOpenAt = schedule == null ? null : schedule.salesOpenAt();

        List<Section> wanted = eventDay.sections();
        sections.removeIf(entity -> !wanted.contains(entity.toDomain()));
        List<Section> current = sections.stream().map(SectionEntity::toDomain).toList();
        for (Section section : wanted) {
            if (!current.contains(section)) {
                sections.add(SectionEntity.from(section));
            }
        }
    }

    EventDay toDomain() {
        SaleSchedule schedule = waitingRoomOpensAt == null || salesOpenAt == null
                ? null
                : new SaleSchedule(waitingRoomOpensAt, salesOpenAt);
        return EventDay.restore(new EventDayId(id), new EventId(eventId), startsAt,
                sections.stream().map(SectionEntity::toDomain).toList(), status, schedule);
    }
}
