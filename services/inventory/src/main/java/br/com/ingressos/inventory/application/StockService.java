package br.com.ingressos.inventory.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Monta o estoque de uma sessão publicada. Receber a mesma sessão duas vezes não duplica nada. */
@Service
@Transactional
public class StockService {

    /** Nome deste consumidor no registro de eventos processados. */
    static final String CONSUMER = "inventory.stock";

    private final StockRegistry stock;
    private final ProcessedEventLog processed;

    public StockService(StockRegistry stock, ProcessedEventLog processed) {
        this.stock = stock;
        this.processed = processed;
    }

    /**
     * Monta o estoque a partir do evento {@code EventDayPublished}. O registro do evento e o estoque
     * são gravados juntos: se a montagem falhar, o evento não fica marcado e é processado de novo.
     */
    public void register(UUID eventId, PublishedEventDay eventDay) {
        if (processed.firstTime(CONSUMER, eventId)) {
            register(eventDay);
        }
    }

    /** Também idempotente pela sessão: a mesma sessão, vinda de outro evento, não duplica o estoque. */
    public void register(PublishedEventDay eventDay) {
        if (!stock.exists(eventDay.eventDayId())) {
            stock.register(eventDay);
        }
    }
}
