package br.com.ingressos.inventory.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A virada exata do lote num setor numerado: quem pega a última vaga de um lote faz o próximo valer.
 *
 * <p>O lote é só o preço; o estoque é do setor. A contagem de cada lote só anda para a frente: uma
 * reserva que vence ou é liberada devolve o assento ao setor, mas não "desconta" a vaga do lote. Por
 * isso o lote vigente nunca volta, e o assento devolvido é vendido pelo preço de agora.
 *
 * <p>Os assentos de uma reserva recebem preço um a um, na ordem: uma reserva que atravessa a virada paga
 * cada assento pelo lote dele.
 *
 * <p>Por enquanto só a virada por quantidade. Um lote que vira por data fica vigente até a data ser
 * tratada (ainda não feito).
 */
public final class PriceLadder {

    private PriceLadder() {
    }

    /** Um lote do setor: o preço e quantas vagas ele tem; sem quantidade, vale até esgotar. */
    public record Tier(String name, Money price, @Nullable Integer maxQuantity) {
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
        int current = at.current();
        int taken = at.takenInCurrent();
        var prices = new ArrayList<Money>();
        var advances = new ArrayList<Advance>();
        for (int i = 0; i < seats; i++) {
            Tier tier = tiers.get(current);
            prices.add(tier.price());
            taken++;
            boolean last = current == tiers.size() - 1;
            Integer max = tier.maxQuantity();
            if (!last && max != null && taken >= max) {
                Tier next = tiers.get(current + 1);
                advances.add(new Advance(tier.name(), next.name(), next.price()));
                current++;
                taken = 0;
            }
        }
        return new Assignment(prices, new Position(current, taken), advances);
    }
}
