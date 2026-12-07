package br.com.ingressos.principal.catalog.adapter.persistence;

import br.com.ingressos.principal.catalog.application.EventDayRepository;
import br.com.ingressos.principal.catalog.domain.EventDay;
import br.com.ingressos.principal.catalog.domain.EventDayId;
import br.com.ingressos.principal.catalog.domain.EventId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** Adaptador da porta {@link EventDayRepository} com JPA. */
@Repository
class JpaEventDayRepository implements EventDayRepository {

    private final EventDayJpaRepository jpa;

    JpaEventDayRepository(EventDayJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<EventDay> findById(EventDayId id) {
        return jpa.findById(id.value()).map(EventDayEntity::toDomain);
    }

    @Override
    public List<EventDay> findByEventId(EventId eventId) {
        return jpa.findByEventIdOrderByStartsAt(eventId.value()).stream().map(EventDayEntity::toDomain).toList();
    }

    @Override
    public void save(EventDay eventDay) {
        EventDayEntity entity = jpa.findById(eventDay.id().value())
                .orElseGet(() -> new EventDayEntity(eventDay.id().value()));
        entity.copyFrom(eventDay);
        jpa.save(entity);
    }
}
