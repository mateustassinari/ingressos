package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.AvailabilityChanged;
import br.com.ingressos.inventory.domain.EventDayId;
import java.util.List;
import java.util.Optional;

/** Porta: conta as vagas de uma sessão e lembra o último aviso. */
public interface AvailabilityNotices {

    List<EventDayId> eventDays();

    /**
     * Conta de novo e grava, dentro da transação de quem chama.
     *
     * @return vazio se nada mudou desde o último aviso
     */
    Optional<AvailabilityChanged> refresh(EventDayId eventDayId);
}
