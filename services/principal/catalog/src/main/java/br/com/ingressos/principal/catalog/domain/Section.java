package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Setor de uma sessão, com a tabela de lotes. Valor imutável: antes de publicar, mudar um setor
 * é trocá-lo por outro; depois de publicar, nada muda no v1.
 *
 * @param seatMap presente só no setor numerado
 */
public record Section(String name, SectionMode mode, int capacity, @Nullable SeatMap seatMap,
        List<PriceTier> priceTiers) {

    /**
     * Teto de lugares por setor. Acima do maior setor real de um estádio, e um limite técnico: o
     * Inventário monta o estoque a partir da publicação, e um setor sem teto (bilhões de assentos)
     * travaria a leitura do tópico e encheria o banco.
     */
    public static final int MAX_CAPACITY = 100_000;

    public Section {
        name = name.strip();
        priceTiers = List.copyOf(priceTiers);
        if (name.isEmpty()) {
            throw new DomainRuleViolation("O setor precisa de um nome");
        }
        if (capacity <= 0 || capacity > MAX_CAPACITY) {
            throw new DomainRuleViolation("O setor " + name + " precisa ter de 1 a " + MAX_CAPACITY + " lugares");
        }
        if ((mode == SectionMode.RESERVED_SEATING) != (seatMap != null)) {
            throw new DomainRuleViolation("Só o setor numerado tem mapa de assentos, e ele é obrigatório");
        }
        if (seatMap != null && seatMap.capacity() != capacity) {
            throw new DomainRuleViolation("A capacidade do setor " + name + " precisa ser a do mapa");
        }
        validateTiers(name, priceTiers);
    }

    /** Pista: só capacidade. */
    public static Section generalAdmission(String name, int capacity, List<PriceTier> priceTiers) {
        return new Section(name, SectionMode.GENERAL_ADMISSION, capacity, null, priceTiers);
    }

    /** Numerado: a capacidade vem do mapa. */
    public static Section reservedSeating(String name, SeatMap seatMap, List<PriceTier> priceTiers) {
        return new Section(name, SectionMode.RESERVED_SEATING, seatMap.capacity(), seatMap, priceTiers);
    }

    /**
     * Regras da tabela de lotes:
     * <ul>
     *   <li>ao menos um lote, sem nomes repetidos;
     *   <li>o preço sobe a cada lote, estritamente (quem chega antes nunca paga mais);
     *   <li>todo lote, menos o último, tem gatilho de virada; o último não tem;
     *   <li>as datas de virada, quando existem, avançam de um lote para o outro.
     * </ul>
     */
    private static void validateTiers(String section, List<PriceTier> tiers) {
        if (tiers.isEmpty()) {
            throw new DomainRuleViolation("O setor " + section + " precisa de ao menos um lote");
        }
        var names = new HashSet<String>();
        PriceTier previous = null;
        Instant previousDate = null;
        for (int i = 0; i < tiers.size(); i++) {
            PriceTier tier = tiers.get(i);
            boolean isLast = i == tiers.size() - 1;
            if (!names.add(tier.name())) {
                throw new DomainRuleViolation("Lote repetido no setor " + section + ": " + tier.name());
            }
            if (previous != null && !tier.price().isGreaterThan(previous.price())) {
                throw new DomainRuleViolation("O preço precisa subir a cada lote: " + tier.name()
                        + " (" + tier.price() + ") não é maior que " + previous.name() + " (" + previous.price() + ")");
            }
            if (!isLast && !tier.hasTrigger()) {
                throw new DomainRuleViolation("O lote " + tier.name() + " precisa de um gatilho de virada"
                        + " (quantidade ou data), senão os lotes seguintes nunca valeriam");
            }
            if (isLast && tier.hasTrigger()) {
                throw new DomainRuleViolation("O último lote (" + tier.name() + ") vale até esgotar"
                        + " e não tem gatilho de virada");
            }
            Instant date = tier.availableUntil();
            if (date != null) {
                if (previousDate != null && !date.isAfter(previousDate)) {
                    throw new DomainRuleViolation("As datas de virada precisam avançar a cada lote: " + tier.name());
                }
                previousDate = date;
            }
            previous = tier;
        }
    }
}
