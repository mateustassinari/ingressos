package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.EventDayId;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Avisa a Fila de quantas vagas restam, para ela parar de chamar quando não há nenhuma e dizer "esgotado" a quem não
 * tem mais chance. O aviso sai pelo outbox, no máximo um por rodada em cada sessão, e só quando o número muda.
 */
@Service
public class AvailabilityService {

    private static final Logger LOG = LoggerFactory.getLogger(AvailabilityService.class);

    private final AvailabilityNotices notices;
    private final ChangedEventDays changed;
    private final InventoryEventPublisher events;
    private final TransactionOperations transactions;
    private final AtomicBoolean checkedAll = new AtomicBoolean();

    AvailabilityService(AvailabilityNotices notices, ChangedEventDays changed, InventoryEventPublisher events,
            TransactionOperations transactions) {
        this.notices = notices;
        this.changed = changed;
        this.events = events;
        this.transactions = transactions;
    }

    /** Uma rodada, com uma transação por sessão: a falha de uma não segura as outras, e ela é tentada de novo. */
    public void announceChanges() {
        if (!checkedAll.get()) {
            notices.eventDays().forEach(changed::add);
            checkedAll.set(true);
        }
        for (EventDayId eventDay : changed.take()) {
            try {
                transactions.executeWithoutResult(status -> notices.refresh(eventDay).ifPresent(events::publish));
            } catch (RuntimeException e) {
                changed.add(eventDay);
                LOG.error("Falha ao contar as vagas da sessão {}; tenta de novo na próxima rodada", eventDay.value(), e);
            }
        }
    }
}
