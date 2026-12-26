package br.com.ingressos.queue.domain;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A volta aos poucos depois de uma pausa (ADR 10): um PSP que acabou de voltar já recebe as cobranças que ficaram
 * paradas.
 *
 * @param startPeoplePerSecond o ritmo de cada sala assim que a pausa acaba
 * @param increase quanto o ritmo sobe em cada degrau
 * @param step quanto dura cada degrau
 */
public record CallingRamp(int startPeoplePerSecond, int increase, Duration step) {

    public CallingRamp {
        if (startPeoplePerSecond < 1 || increase < 1 || step.toMillis() < 1) {
            throw new IllegalArgumentException("A volta da fila precisa de um ritmo inicial, um aumento e um intervalo");
        }
    }

    /** O ritmo de agora: o da rampa enquanto ela dura, e depois o normal. */
    public CallingPace paceAt(CallingPace normal, @Nullable Instant resumedAt, Instant now) {
        if (resumedAt == null) {
            return normal;
        }
        long steps = Math.max(0, Duration.between(resumedAt, now).toMillis()) / step.toMillis();
        long people = startPeoplePerSecond + Math.min(steps, normal.peoplePerSecond()) * increase;
        return people >= normal.peoplePerSecond() ? normal : new CallingPace((int) people);
    }
}
