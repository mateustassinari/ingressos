package br.com.ingressos.principal.identity.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.util.Locale;
import java.util.regex.Pattern;

/** E-mail do login, sempre em minúsculas: Ana@exemplo.com e ana@exemplo.com são a mesma conta. */
public record Email(String value) {

    private static final int MAX = 254;
    // Só o formato geral. Se o endereço existe, só um e-mail de confirmação diria.
    private static final Pattern FORMAT = Pattern.compile("[^\\s@]+@[^\\s@.]+(\\.[^\\s@.]+)+");

    public Email {
        value = value.strip().toLowerCase(Locale.ROOT);
        if (value.length() > MAX || !FORMAT.matcher(value).matches()) {
            throw new DomainRuleViolation("E-mail inválido.");
        }
    }
}
