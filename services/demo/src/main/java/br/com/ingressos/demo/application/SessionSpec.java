package br.com.ingressos.demo.application;

import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/** A sessão que uma cena publica: um setor numerado, as fileiras e os lotes. */
public record SessionSpec(String eventName, String section, List<Row> rows, List<Tier> tiers) {

    public record Row(String label, int seats) {
    }

    /** {@code price} em reais, como a API do catálogo recebe ("140.00"); {@code maxQuantity} nulo: sem limite. */
    public record Tier(String name, String price, @Nullable Integer maxQuantity) {
    }

    /** Os rótulos de todos os assentos, na ordem fileira e número. */
    public List<String> seatLabels() {
        return rows.stream()
                .flatMap(row -> IntStream.rangeClosed(1, row.seats()).mapToObj(n -> row.label() + n))
                .toList();
    }
}
