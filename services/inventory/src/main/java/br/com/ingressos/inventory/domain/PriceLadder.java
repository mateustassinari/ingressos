package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A virada exata do lote num setor: o lote acaba quando a última vaga dele é pega ou quando a data dele chega, o que
 * vier primeiro, e o próximo passa a valer.
 *
 * <p>O lote é só o preço; o estoque é do setor. A contagem de cada lote só anda para a frente: uma
 * reserva que vence ou é liberada devolve o lugar ao setor, mas não "desconta" a vaga do lote. Por
 * isso o lote vigente nunca volta, e o lugar devolvido é vendido pelo preço de agora.
 *
 * <p>Os ingressos de uma reserva recebem preço um a um, na ordem: uma reserva que atravessa a virada paga
 * cada ingresso pelo lote dele.
 *
 * <p>As vagas que sobram num lote encerrado pela data não se perdem: continuam no setor, pelo preço do lote seguinte.
 */
public final class PriceLadder {

    private PriceLadder() {
    }

    /**
     * Um lote do setor.
     *
     * @param maxQuantity quantas vagas ele tem; null se não acaba por quantidade
     * @param ended se a data dele já chegou
     */
    public record Tier(String name, Money price, @Nullable Integer maxQuantity, boolean ended) {

        /** Um lote que a data ainda não encerrou. */
        public Tier(String name, Money price, @Nullable Integer maxQuantity) {
            this(name, price, maxQuantity, false);
        }

        /** O lote como está em {@code now}: na hora marcada, ele já não vale. */
        public static Tier at(Instant now, String name, Money price, @Nullable Integer maxQuantity,
                @Nullable Instant availableUntil) {
            return new Tier(name, price, maxQuantity, availableUntil != null && !now.isBefore(availableUntil));
        }
    }

    /** O lote vigente (posição na lista) e quantas vagas ele já entregou. */
    public record Position(int current, int takenInCurrent) {

        public Position {
            if (current < 0 || takenInCurrent < 0) {
                throw new IllegalArgumentException("Posição de lote inválida: " + current + "/" + takenInCurrent);
            }
        }
    }

    /** O lote mudou: o próximo assento já sai pelo preço novo. */
    public record Advance(String fromTier, String toTier, Money newPrice) {
    }

    /** O preço de cada assento, na ordem, a posição depois deles e as viradas que aconteceram. */
    public record Assignment(List<Money> prices, Position next, List<Advance> advances) {

        public Assignment {
            prices = List.copyOf(prices);
            advances = List.copyOf(advances);
        }
    }

    public static Assignment assign(List<Tier> tiers, Position at, int seats) {
        if (tiers.isEmpty()) {
            throw new DomainRuleViolation("O setor não tem lotes");
        }
        if (at.current() >= tiers.size()) {
            throw new IllegalArgumentException("Lote vigente fora da lista: " + at.current());
        }
        var advances = new ArrayList<Advance>();
        Position start = skipEnded(tiers, at, advances);
        int current = start.current();
        int taken = start.takenInCurrent();
        var prices = new ArrayList<Money>();
        for (int i = 0; i < seats; i++) {
            Tier tier = tiers.get(current);
            prices.add(tier.price());
            taken++;
            boolean last = current == tiers.size() - 1;
            Integer max = tier.maxQuantity();
            if (!last && max != null && taken >= max) {
                advances.add(advance(tiers, current));
                // O próximo pode ter acabado pela data antes de vender a primeira vaga.
                current = skipEnded(tiers, new Position(current + 1, 0), advances).current();
                taken = 0;
            }
        }
        return new Assignment(prices, new Position(current, taken), advances);
    }

    /** O lote que vale agora, para mostrar: o gravado, ou um seguinte, se a data dele chegou e ninguém reservou depois. */
    public static Position current(List<Tier> tiers, Position at) {
        return skipEnded(tiers, at, new ArrayList<>());
    }

    private static Position skipEnded(List<Tier> tiers, Position at, List<Advance> advances) {
        int current = at.current();
        while (current < tiers.size() - 1 && tiers.get(current).ended()) {
            advances.add(advance(tiers, current));
            current++;
        }
        return current == at.current() ? at : new Position(current, 0);
    }

    private static Advance advance(List<Tier> tiers, int from) {
        Tier next = tiers.get(from + 1);
        return new Advance(tiers.get(from).name(), next.name(), next.price());
    }
}
