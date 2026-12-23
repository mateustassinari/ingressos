package br.com.ingressos.queue.adapter.scheduling;

import br.com.ingressos.queue.application.WaitingRoomService;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Apaga, a cada minuto, os tokens de verificação que já venceram. */
@Component
class UsedTokensCleanupJob {

    private final WaitingRoomService waitingRooms;

    UsedTokensCleanupJob(WaitingRoomService waitingRooms) {
        this.waitingRooms = waitingRooms;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    void cleanUp() {
        waitingRooms.forgetExpiredTokens();
    }
}
