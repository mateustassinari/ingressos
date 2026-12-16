package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.EventDayId;

/** O Inventário não tem estoque para esta sessão: ela não existe ou ainda não foi publicada. */
public class EventDayNotFoundException extends RuntimeException {

    public EventDayNotFoundException(EventDayId eventDayId) {
        super("Não há estoque para a sessão " + eventDayId.value());
    }
}
