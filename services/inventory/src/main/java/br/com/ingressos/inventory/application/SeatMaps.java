package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.EventDayId;
import java.util.Optional;

/** Porta: leitura do mapa de assentos de uma sessão. Vazio se o estoque da sessão não existe. */
public interface SeatMaps {

    Optional<SeatMap> find(EventDayId eventDayId);
}
