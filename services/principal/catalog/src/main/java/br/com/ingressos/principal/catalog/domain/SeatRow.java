package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;

/** Uma fileira do mapa: rótulo ("F") e quantidade de assentos, numerados de 1 a {@code seats}. */
public record SeatRow(String label, int seats) {

    public SeatRow {
        label = label.strip();
        if (label.isEmpty()) {
            throw new DomainRuleViolation("A fileira precisa de um rótulo");
        }
        if (seats <= 0) {
            throw new DomainRuleViolation("A fileira " + label + " precisa de ao menos um assento");
        }
    }
}
