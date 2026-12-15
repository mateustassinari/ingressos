package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.util.HashSet;
import java.util.List;

/**
 * Disposição dos assentos de um setor numerado. No v1, fileiras sem falhas na numeração.
 * Fica congelado quando a sessão é publicada.
 */
public record SeatMap(List<SeatRow> rows) {

    public SeatMap {
        rows = List.copyOf(rows);
        if (rows.isEmpty()) {
            throw new DomainRuleViolation("O mapa precisa de ao menos uma fileira");
        }
        var labels = new HashSet<String>();
        for (SeatRow row : rows) {
            if (!labels.add(row.label())) {
                throw new DomainRuleViolation("Fileira repetida no mapa: " + row.label());
            }
        }
    }

    /** Em {@code long} na soma: muitas fileiras grandes passariam do limite do {@code int}. */
    public int capacity() {
        long total = rows.stream().mapToLong(SeatRow::seats).sum();
        return (int) Math.min(total, Integer.MAX_VALUE);
    }
}
