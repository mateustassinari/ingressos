package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.EventDayId;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * As sessões em que alguma reserva mudou desde o último aviso à Fila: só elas são contadas de novo. Fica em memória; o
 * que se perder num reinício é recuperado, porque o serviço confere todas quando liga.
 */
@Component
public class ChangedEventDays {

    private final Set<EventDayId> changed = ConcurrentHashMap.newKeySet();

    /** Marca só depois do commit: antes, a contagem ainda não veria a mudança. */
    public void addAfterCommit(EventDayId eventDayId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            changed.add(eventDayId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                changed.add(eventDayId);
            }
        });
    }

    void add(EventDayId eventDayId) {
        changed.add(eventDayId);
    }

    /** Tira a marca antes da contagem: uma mudança durante ela marca de novo. */
    Set<EventDayId> take() {
        var taken = Set.copyOf(changed);
        changed.removeAll(taken);
        return taken;
    }
}
