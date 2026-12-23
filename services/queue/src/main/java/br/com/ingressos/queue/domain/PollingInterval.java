package br.com.ingressos.queue.domain;

import java.time.Duration;

/**
 * De quanto em quanto tempo a página pergunta a posição. Quem está longe espera mais entre uma pergunta e
 * outra: o número dele demora a fazer diferença, e é onde está a maioria das pessoas.
 */
public final class PollingInterval {

    private static final Duration NEAR = Duration.ofSeconds(5);
    private static final Duration MIDDLE = Duration.ofSeconds(10);
    private static final Duration FAR = Duration.ofSeconds(15);

    private PollingInterval() {
    }

    public static Duration forPeopleAhead(long peopleAhead) {
        if (peopleAhead < 1_000) {
            return NEAR;
        }
        return peopleAhead < 10_000 ? MIDDLE : FAR;
    }
}
