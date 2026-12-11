package br.com.ingressos.inventory.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Monta o estoque de uma sessão publicada. Idempotente: receber a mesma sessão duas vezes não duplica nada. */
@Service
@Transactional
public class StockService {

    private final StockRegistry stock;

    public StockService(StockRegistry stock) {
        this.stock = stock;
    }

    public void register(PublishedEventDay eventDay) {
        if (!stock.exists(eventDay.eventDayId())) {
            stock.register(eventDay);
        }
    }
}
