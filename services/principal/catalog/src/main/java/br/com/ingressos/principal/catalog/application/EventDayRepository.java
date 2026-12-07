package br.com.ingressos.principal.catalog.application;

import br.com.ingressos.principal.catalog.domain.EventDay;
import br.com.ingressos.principal.catalog.domain.EventDayId;
import br.com.ingressos.principal.catalog.domain.EventId;
import java.util.List;
import java.util.Optional;

/** Porta de saída: onde as sessões ficam guardadas. */
public interface EventDayRepository {

    Optional<EventDay> findById(EventDayId id);

    List<EventDay> findByEventId(EventId eventId);

    void save(EventDay eventDay);
}
