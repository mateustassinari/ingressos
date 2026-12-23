package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.WaitingRoom;
import java.util.Optional;

/** Porta: as salas de espera das sessões publicadas. */
public interface WaitingRooms {

    /** Grava a sala; se a sessão já tem uma, não muda nada. */
    void addIfAbsent(WaitingRoom room);

    Optional<WaitingRoom> find(EventDayId eventDayId);
}
