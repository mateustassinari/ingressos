package br.com.ingressos.queue.domain;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * O ritmo da chamada: quantas pessoas por segundo, em cada sala. É o que protege o Inventário do pico.
 *
 * <p>Depois de uma parada (o serviço caiu, por exemplo), o ritmo volta ao normal sem descontar o atraso: chamar
 * de uma vez todas as pessoas do tempo parado criaria o pico que a fila existe para evitar.
 */
public record CallingPace(int peoplePerSecond) {

    private static final Duration FIRST = Duration.ofSeconds(1);
    private static final Duration MAX_CATCH_UP = Duration.ofSeconds(2);

    public CallingPace {
        if (peoplePerSecond < 1 || peoplePerSecond > 1_000) {
            throw new IllegalArgumentException("O ritmo da chamada vai de 1 a 1000 pessoas por segundo");
        }
    }

    /**
     * Quantas pessoas chamar agora.
     *
     * @param spentUntil até quando o ritmo fica gasto depois disso; a sobra de tempo vale para a próxima vez
     */
    public record Turn(int people, Instant spentUntil) {
    }

    public Turn next(@Nullable Instant spentUntil, Instant now) {
        Instant oldest = now.minus(MAX_CATCH_UP);
        Instant from = spentUntil == null ? now.minus(FIRST) : spentUntil.isBefore(oldest) ? oldest : spentUntil;
        long elapsed = Math.max(0, Duration.between(from, now).toMillis());
        int people = (int) (elapsed * peoplePerSecond / 1_000);
        return new Turn(people, from.plusMillis(people * 1_000L / peoplePerSecond));
    }
}
