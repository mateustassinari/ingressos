package br.com.ingressos.principal.catalog.adapter.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface EventDayJpaRepository extends JpaRepository<EventDayEntity, UUID> {

    List<EventDayEntity> findByEventIdOrderByStartsAt(UUID eventId);
}
