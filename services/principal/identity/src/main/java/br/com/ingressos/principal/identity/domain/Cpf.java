package br.com.ingressos.principal.identity.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.util.regex.Pattern;

/**
 * CPF com os dígitos verificadores certos, guardado só com os 11 números. Dígito certo não quer dizer que o
 * CPF existe: isso é com o fornecedor da verificação.
 *
 * <p>O {@code toString} sai mascarado, para o número não parar num log por descuido.
 */
public record Cpf(String digits) {

    private static final Pattern FORMAT = Pattern.compile("[0-9]{3}\\.?[0-9]{3}\\.?[0-9]{3}-?[0-9]{2}");

    public Cpf {
        if (!FORMAT.matcher(digits).matches()) {
            throw invalid();
        }
        digits = digits.replace(".", "").replace("-", "");
        // 111.111.111-11 e parecidos passam na conta, mas não são CPFs.
        boolean allEqual = digits.chars().distinct().count() == 1;
        if (allEqual || digit(digits, 9) != digits.charAt(9) - '0' || digit(digits, 10) != digits.charAt(10) - '0') {
            throw invalid();
        }
    }

    /** Como o dono da conta vê: {@code ***.456.789-**}. */
    public String masked() {
        return "***." + digits.substring(3, 6) + "." + digits.substring(6, 9) + "-**";
    }

    @Override
    public String toString() {
        return masked();
    }

    /** O dígito verificador da posição pedida: soma ponderada dos anteriores, módulo 11. */
    private static int digit(String digits, int position) {
        int sum = 0;
        for (int i = 0; i < position; i++) {
            sum += (digits.charAt(i) - '0') * (position + 1 - i);
        }
        int rest = sum * 10 % 11;
        return rest == 10 ? 0 : rest;
    }

    private static DomainRuleViolation invalid() {
        return new DomainRuleViolation("CPF inválido. Confira os números.");
    }
}
