package br.com.ingressos.shared;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;

/**
 * Valor em reais, guardado em centavos. Nunca negativo.
 *
 * <p>Centavos em {@code long}, e não {@code double}: 0,1 + 0,2 em ponto flutuante não dá 0,3,
 * e dinheiro não pode ter erro de arredondamento. A plataforma vende só em reais.
 */
public record Money(long cents) implements Comparable<Money> {

    public static final Money ZERO = new Money(0);

    public Money {
        if (cents < 0) {
            throw new DomainRuleViolation("Valor não pode ser negativo: " + cents + " centavos");
        }
    }

    public static Money ofCents(long cents) {
        return new Money(cents);
    }

    /** A partir de reais com até duas casas decimais: {@code Money.of("150.00")}. */
    public static Money of(String reais) {
        try {
            return new Money(new BigDecimal(reais).movePointRight(2).longValueExact());
        } catch (ArithmeticException | NumberFormatException e) {
            throw new DomainRuleViolation("Valor inválido: " + reais);
        }
    }

    public Money plus(Money other) {
        return new Money(Math.addExact(cents, other.cents));
    }

    public boolean isGreaterThan(Money other) {
        return cents > other.cents;
    }

    /** Valor em reais com duas casas e ponto decimal ("150.00"), para APIs e arquivos. */
    public String toPlainString() {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    @Override
    public int compareTo(Money other) {
        return Long.compare(cents, other.cents);
    }

    @Override
    public String toString() {
        // O formato do JDK usa espaço não separável depois de "R$"; troca por espaço comum.
        return NumberFormat.getCurrencyInstance(Locale.of("pt", "BR"))
                .format(BigDecimal.valueOf(cents, 2))
                .replace('\u00A0', ' ');
    }
}
