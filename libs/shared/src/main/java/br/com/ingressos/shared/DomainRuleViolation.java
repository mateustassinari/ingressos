package br.com.ingressos.shared;

/**
 * Uma regra de negócio foi violada (ex.: aprovar um evento que não foi submetido).
 * A mensagem é para quem usa o sistema; a borda HTTP a devolve como erro de negócio.
 */
public class DomainRuleViolation extends RuntimeException {

    public DomainRuleViolation(String message) {
        super(message);
    }
}
