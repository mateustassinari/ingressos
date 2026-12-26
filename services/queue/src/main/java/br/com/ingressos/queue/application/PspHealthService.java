package br.com.ingressos.queue.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Para de chamar pessoas quando o PSP cai e volta quando ele volta (ADR 10). Ninguém perde o lugar por isso. */
@Service
public class PspHealthService {

    static final String CONSUMER = "queue.calling-pause";

    private static final Logger LOG = LoggerFactory.getLogger(PspHealthService.class);

    private final CallingPause pause;
    private final CallingLine line;
    private final ProcessedEventLog processed;
    private final CallingSettings settings;
    private final Clock clock;

    PspHealthService(CallingPause pause, CallingLine line, ProcessedEventLog processed, CallingSettings settings,
            Clock clock) {
        this.pause = pause;
        this.line = line;
        this.processed = processed;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Na volta, quem tinha sido chamado e ainda não confirmou ganha o prazo inteiro de novo: a página dele passou a
     * pausa toda dizendo para esperar.
     */
    @Transactional
    public void changed(UUID eventId, boolean available) {
        if (!processed.firstTime(CONSUMER, eventId)) {
            return;
        }
        if (!available) {
            if (pause.pause()) {
                LOG.warn("O PSP está fora do ar: chamada pausada em todas as salas");
            }
            return;
        }
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        if (pause.resume(now)) {
            int renewed = line.renewCalls(now.plus(settings.presenceWindow()));
            LOG.info("O PSP voltou: a chamada recomeça aos poucos, e {} pessoas ganharam prazo novo", renewed);
        }
    }
}
