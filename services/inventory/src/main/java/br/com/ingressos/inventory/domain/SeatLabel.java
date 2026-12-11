package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Posição de um assento no setor: fileira e número ("F12"). Igual em qualquer sessão do mesmo mapa,
 * por isso é o que o comprador pede; o id interno do assento fica no banco.
 */
public record SeatLabel(String row, int number) implements Comparable<SeatLabel> {

    private static final Pattern FORMAT = Pattern.compile("([A-Za-z]{1,3})(\\d{1,4})");

    public SeatLabel {
        row = row.strip().toUpperCase(Locale.ROOT);
        if (row.isEmpty() || number <= 0) {
            throw new DomainRuleViolation("Assento inválido: " + row + number);
        }
    }

    /** {@code "F12"} vira fileira F, número 12. */
    public static SeatLabel parse(String text) {
        var matcher = FORMAT.matcher(text.strip());
        if (!matcher.matches()) {
            throw new DomainRuleViolation("Assento inválido: \"" + text + "\" (use fileira e número, como F12)");
        }
        return new SeatLabel(matcher.group(1), Integer.parseInt(matcher.group(2)));
    }

    @Override
    public int compareTo(SeatLabel other) {
        int byRow = row.compareTo(other.row);
        return byRow != 0 ? byRow : Integer.compare(number, other.number);
    }

    @Override
    public String toString() {
        return row + number;
    }
}
