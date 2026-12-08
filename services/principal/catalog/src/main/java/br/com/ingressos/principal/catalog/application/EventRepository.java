package br.com.ingressos.principal.catalog.application;

import br.com.ingressos.principal.catalog.domain.Event;
import br.com.ingressos.principal.catalog.domain.EventId;
import java.util.Optional;

/** Porta de saída: onde os eventos ficam guardados. A implementação é um adaptador. */
public interface EventRepository {

    Optional<Event> findById(EventId id);

    void save(Event event);
}
