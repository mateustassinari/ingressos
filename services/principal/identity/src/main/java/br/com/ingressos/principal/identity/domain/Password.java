package br.com.ingressos.principal.identity.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.nio.charset.StandardCharsets;

/**
 * Senha escolhida no cadastro: 10 caracteres ou mais, com uma letra maiúscula e um símbolo.
 * O {@code toString} não mostra a senha.
 */
public record Password(String value) {

    private static final int MIN_LENGTH = 10;
    /** O bcrypt só usa os primeiros 72 bytes: uma senha maior teria um pedaço ignorado. */
    private static final int MAX_BYTES = 72;

    public Password {
        if (value.codePointCount(0, value.length()) < MIN_LENGTH) {
            throw new DomainRuleViolation("A senha precisa de pelo menos " + MIN_LENGTH + " caracteres.");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new DomainRuleViolation("A senha é longa demais.");
        }
        if (value.codePoints().noneMatch(Character::isUpperCase)) {
            throw new DomainRuleViolation("A senha precisa de uma letra maiúscula.");
        }
        if (value.codePoints().noneMatch(Password::isSymbol)) {
            throw new DomainRuleViolation("A senha precisa de um símbolo, como ! ou #.");
        }
    }

    @Override
    public String toString() {
        return "Password[***]";
    }

    private static boolean isSymbol(int character) {
        return !Character.isLetterOrDigit(character) && !Character.isWhitespace(character);
    }
}
