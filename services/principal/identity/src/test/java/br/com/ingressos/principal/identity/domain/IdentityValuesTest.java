package br.com.ingressos.principal.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNoException;

import br.com.ingressos.shared.DomainRuleViolation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IdentityValuesTest {

    @ParameterizedTest
    @ValueSource(strings = {"529.982.247-25", "52998224725"})
    void cpfIsAcceptedWithOrWithoutPunctuation(String text) {
        assertThat(new Cpf(text).digits()).isEqualTo("52998224725");
    }

    @ParameterizedTest
    @ValueSource(strings = {"52998224724", "52998224735", "11111111111", "5299822472", "529982247250", "", "abc",
        "529 982 247 25"})
    void invalidCpfIsRefusedWithoutEchoingIt(String text) {
        assertThatExceptionOfType(DomainRuleViolation.class).isThrownBy(() -> new Cpf(text))
                .withMessage("CPF inválido. Confira os números.");
    }

    @Test
    void cpfNeverShowsTheWholeNumber() {
        var cpf = new Cpf("52998224725");

        assertThat(cpf.masked()).isEqualTo("***.982.247-**");
        assertThat(cpf).hasToString("***.982.247-**");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ingresso!1", "Senha com espaço#", "ÁRVORE-verde"})
    void passwordWithLengthUpperCaseAndSymbolIsAccepted(String text) {
        assertThatNoException().isThrownBy(() -> new Password(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ingress!1", "ingresso!1", "Ingresso12", "Ingresso 12", ""})
    void passwordMissingARuleIsRefused(String text) {
        assertThatExceptionOfType(DomainRuleViolation.class).isThrownBy(() -> new Password(text));
    }

    /** O bcrypt ignora o que passa de 72 bytes; letra acentuada ocupa dois. */
    @Test
    void passwordGoesUpTo72Bytes() {
        assertThatNoException().isThrownBy(() -> new Password("A!" + "a".repeat(70)));
        assertThatExceptionOfType(DomainRuleViolation.class).isThrownBy(() -> new Password("A!" + "a".repeat(71)));
        assertThatExceptionOfType(DomainRuleViolation.class).isThrownBy(() -> new Password("A!" + "ã".repeat(36)));
        assertThat(new Password("Ingresso!1")).hasToString("Password[***]");
    }

    @Test
    void emailIsNormalized() {
        assertThat(new Email(" Ana@Exemplo.COM ").value()).isEqualTo("ana@exemplo.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ana", "ana@", "@exemplo.com", "ana@exemplo", "a na@exemplo.com", "ana@@exemplo.com"})
    void invalidEmailIsRefused(String text) {
        assertThatExceptionOfType(DomainRuleViolation.class).isThrownBy(() -> new Email(text));
    }
}
