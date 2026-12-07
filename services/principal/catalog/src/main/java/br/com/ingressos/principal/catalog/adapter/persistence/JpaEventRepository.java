package br.com.ingressos.principal.catalog.adapter.persistence;

import br.com.ingressos.principal.catalog.application.EventRepository;
import br.com.ingressos.principal.catalog.domain.Event;
import br.com.ingressos.principal.catalog.domain.EventId;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** Adaptador da porta {@link EventRepository} com JPA. */
@Repository
class JpaEventRepository implements EventRepository {

    private final EventJpaRepository jpa;

    JpaEventRepository(EventJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Event> findById(EventId id) {
        return jpa.findById(id.value()).map(EventEntity::toDomain);
    }

    /**
     * Na mesma transação, o {@code findById} devolve a entidade já carregada (cache do JPA), com a
     * versão lida no início: se outra transação mudou o evento nesse meio-tempo, o commit falha.
     */
    @Override
    public void save(Event event) {
        EventEntity entity = jpa.findById(event.id().value()).orElseGet(() -> new EventEntity(event.id().value()));
        entity.copyFrom(event);
        jpa.save(entity);
    }
}
