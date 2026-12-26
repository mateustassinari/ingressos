package br.com.ingressos.queue.application;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Porta: a pausa da chamada, igual para todas as salas e para todas as instâncias da Fila. */
public interface CallingPause {

    /**
     * A situação da chamada.
     *
     * @param resumedAt quando a última pausa acabou; nulo se nunca houve uma
     */
    record State(boolean paused, @Nullable Instant resumedAt) {
    }

    State current();

    /**
     * O mesmo que {@link #current()}, mas segura a situação até o fim da transação: quem está chamando pessoas termina
     * antes de a pausa valer, e depois dela ninguém mais é chamado.
     */
    State hold();

    /**
     * Começa a pausa.
     *
     * @return false se já estava pausada
     */
    boolean pause();

    /**
     * Termina a pausa.
     *
     * @return false se não estava pausada
     */
    boolean resume(Instant now);
}
