package br.com.ingressos.inventory.application;

import br.com.ingressos.shared.DomainRuleViolation;
import java.util.regex.Pattern;

/**
 * Identificador que o app gera para cada intenção de reservar e repete nas novas tentativas.
 * Com ele, uma repetição (timeout, clique duplo) devolve a reserva já feita em vez de reservar de novo.
 */
public record IdempotencyKey(String value) {

    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_.:-]{1,100}");

    public IdempotencyKey {
        value = value.strip();
        if (!FORMAT.matcher(value).matches()) {
            throw new DomainRuleViolation(
                    "Idempotency-Key inválida: use de 1 a 100 letras, números ou os sinais _ . : -");
        }
    }
}
