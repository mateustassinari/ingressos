package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Uma fileira do mapa: rótulo ("F") e quantidade de assentos, numerados de 1 a {@code seats}.
 *
 * <p>O formato acompanha o do assento no Inventário ({@code F12}: 1 a 3 letras e até 4 dígitos). Uma
 * fileira fora dele seria publicada, mas ninguém conseguiria reservar os assentos dela.
 */
public record SeatRow(String label, int seats) {

    /** O maior número de assento que o Inventário aceita (4 dígitos). */
    public static final int MAX_SEATS = 9_999;

    private static final Pattern LABEL = Pattern.compile("[A-Z]{1,3}");

    public SeatRow {
        label = label.strip().toUpperCase(Locale.ROOT);
        if (!LABEL.matcher(label).matches()) {
            throw new DomainRuleViolation("Fileira inválida: \"" + label + "\" (use de 1 a 3 letras, como F ou AB)");
        }
        if (seats <= 0 || seats > MAX_SEATS) {
            throw new DomainRuleViolation("A fileira " + label + " precisa ter de 1 a " + MAX_SEATS + " assentos");
        }
    }
}
