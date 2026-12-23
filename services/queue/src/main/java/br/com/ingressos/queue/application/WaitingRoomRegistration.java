package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.WaitingRoom;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cria a sala de uma sessão publicada pelo catálogo. Receber a mesma sessão duas vezes não muda nada. */
@Service
public class WaitingRoomRegistration {

    static final String CONSUMER = "queue.waiting-room";

    private final WaitingRooms rooms;
    private final ProcessedEventLog processed;

    public WaitingRoomRegistration(WaitingRooms rooms, ProcessedEventLog processed) {
        this.rooms = rooms;
        this.processed = processed;
    }

    /** O registro do evento e a sala são gravados juntos: se um falhar, o evento é processado de novo. */
    @Transactional
    public void register(UUID eventId, WaitingRoom room) {
        if (processed.firstTime(CONSUMER, eventId)) {
            rooms.addIfAbsent(room);
        }
    }
}
