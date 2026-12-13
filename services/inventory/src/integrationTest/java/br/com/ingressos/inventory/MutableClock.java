package br.com.ingressos.inventory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * Relógio dos testes de integração: começa na hora real e só anda quando o teste manda.
 * Com ele, a expiração de 10 minutos é testada sem esperar 10 minutos.
 */
public final class MutableClock extends Clock {

    private volatile Instant now = realNow();

    public void advance(Duration duration) {
        now = now.plus(duration);
    }

    public void reset() {
        now = realNow();
    }

    /** Em microssegundos, a precisão do Postgres: o que o teste compara é o que o banco guardou. */
    private static Instant realNow() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("O relógio dos testes é sempre UTC");
    }
}
