package br.com.ingressos.queue.adapter.scheduling;

import br.com.ingressos.queue.application.CallingService;
import br.com.ingressos.queue.application.SoldOutService;
import br.com.ingressos.queue.domain.EventDayId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Chama as próximas pessoas de cada sala, trata as chamadas vencidas e avisa quem não tem mais chance, em intervalos curtos. */
@Component
@ConditionalOnProperty(name = "queue.calling.enabled", havingValue = "true", matchIfMissing = true)
class CallingJob {

    private static final Logger LOG = LoggerFactory.getLogger(CallingJob.class);

    private final CallingService calling;
    private final SoldOutService soldOut;

    CallingJob(CallingService calling, SoldOutService soldOut) {
        this.soldOut = soldOut;
        this.calling = calling;
    }

    /** Uma sala por transação: a falha de uma não atrasa as outras. */
    @Scheduled(fixedRateString = "${queue.calling.interval}")
    void callNext() {
        for (EventDayId room : calling.roomsToCall()) {
            try {
                calling.callNext(room);
            } catch (RuntimeException e) {
                LOG.error("Falha ao chamar as próximas pessoas da sala {}", room.value(), e);
            }
        }
    }

    @Scheduled(fixedDelayString = "${queue.calling.interval}")
    void releaseSoldOut() {
        for (EventDayId room : soldOut.roomsToRelease()) {
            try {
                soldOut.release(room);
            } catch (RuntimeException e) {
                LOG.error("Falha ao liberar a fila da sessão esgotada {}", room.value(), e);
            }
        }
    }

    @Scheduled(fixedDelayString = "${queue.calling.interval}")
    void expireCalls() {
        calling.expireCalls();
    }
}
