package br.com.ingressos.ratelimit;

import java.time.Duration;

/**
 * Uma regra: no máximo {@code limit} vezes a cada {@code window}.
 *
 * @param name aparece na chave do Redis e separa uma contagem da outra
 */
public record RateLimit(String name, int limit, Duration window) {

    public RateLimit {
        if (limit < 1 || window.toMillis() < 1) {
            throw new IllegalArgumentException("O limite " + name + " precisa de um número e de uma janela positivos");
        }
    }
}
