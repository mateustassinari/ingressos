package br.com.ingressos.architecture.fixtures.clock.config;

import java.time.Clock;

/** Permitido: a configuração é o único lugar que cria o relógio real. */
public class ClockConfig {

    public Clock clock() {
        return Clock.systemUTC();
    }
}
