package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.Availability;
import br.com.ingressos.queue.domain.EventDayId;
import java.util.List;
import java.util.Optional;

/** Porta: o último aviso do Inventário sobre as vagas de cada sessão. */
public interface Availabilities {

    /** Guarda o aviso, se for mais novo que o guardado. */
    void save(EventDayId eventDayId, long revision, Availability availability);

    /** Vazio se o Inventário ainda não avisou nada desta sessão. */
    Optional<Availability> find(EventDayId eventDayId);

    /** Sessões sem vaga livre e com alguém esperando. */
    List<EventDayId> withoutTicketsAndPeopleWaiting();
}
