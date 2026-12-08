package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Lote: uma faixa de preço do setor. Não é um saco de vagas: o estoque é do setor,
 * e o lote só diz quanto custa agora.
 *
 * <p>O gatilho de virada é a quantidade vendida neste lote ou a data, o que vier primeiro.
 * O último lote não tem gatilho: vale até o setor esgotar.
 *
 * @param maxQuantity quantos ingressos este lote vende antes de virar; null se não vira por quantidade
 * @param availableUntil até quando este lote vale; null se não vira por data
 */
public record PriceTier(String name, Money price, @Nullable Integer maxQuantity, @Nullable Instant availableUntil) {

    public PriceTier {
        name = name.strip();
        if (name.isEmpty()) {
            throw new DomainRuleViolation("O lote precisa de um nome");
        }
        if (maxQuantity != null && maxQuantity <= 0) {
            throw new DomainRuleViolation("A quantidade do lote " + name + " precisa ser positiva");
        }
    }

    /** Último lote de um setor: sem gatilho de virada. */
    public static PriceTier last(String name, Money price) {
        return new PriceTier(name, price, null, null);
    }

    public boolean hasTrigger() {
        return maxQuantity != null || availableUntil != null;
    }
}
