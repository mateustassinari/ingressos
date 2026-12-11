package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.EventDayId;

/** Porta: onde fica o estoque montado a partir da sessão publicada. */
public interface StockRegistry {

    boolean exists(EventDayId eventDayId);

    void register(PublishedEventDay eventDay);
}
