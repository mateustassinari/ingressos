package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.CallingPace;
import br.com.ingressos.queue.domain.CallingRamp;
import java.time.Duration;

/**
 * Como a fila chama. Valores de partida, a rever com o teste de carga.
 *
 * @param ramp como o ritmo volta depois de uma pausa
 * @param presenceWindow quanto tempo a pessoa tem para confirmar que está ali
 * @param admissionValidity quanto tempo a pessoa tem para reservar depois de confirmar
 * @param secondChanceAfter quantas pessoas passam na frente de quem faltou à primeira chamada
 */
public record CallingSettings(CallingPace pace, CallingRamp ramp, Duration presenceWindow, Duration admissionValidity,
        int secondChanceAfter) {

    public CallingSettings {
        if (presenceWindow.isNegative() || presenceWindow.isZero() || secondChanceAfter < 1) {
            throw new IllegalArgumentException("O prazo de presença e o recuo da segunda chance são positivos");
        }
    }
}
