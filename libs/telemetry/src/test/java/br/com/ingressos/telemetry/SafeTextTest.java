package br.com.ingressos.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SafeTextTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            conta ana.silva+teste@exemplo.com já existe | conta *** já existe
            Key (email)=(ana@exemplo.com) already       | Key (email)=(***) already
            <ana@exemplo.com.br>                        | <***>
            CPF 529.982.247-25 recusado                 | CPF *** recusado
            cpf=52998224725.                            | cpf=***.
            token eyJhbGciOi.eyJzdWIi.c2ln_-x fim       | token *** fim
            Authorization: Bearer abc.def-123           | Authorization: Bearer ***
            """)
    void masksWhatIdentifiesAPerson(String text, String expected) {
        assertThat(SafeText.mask(text)).isEqualTo(expected);
    }

    /** A linha recusada pelo banco vem inteira, com o nome da pessoa. */
    @Test
    void masksTheDetailTheDatabaseGives() {
        assertThat(SafeText.mask("""
                ERROR: null value in column "x" violates not-null constraint
                  Detail: Failing row contains (Ana Silva, 1990-01-01).
                  Where: account"""))
                .contains("null value in column", "Detail: ***", "Where: account")
                .doesNotContain("Ana Silva");
    }

    /** O que ajuda a investigar continua legível. */
    @ParameterizedTest
    @ValueSource(strings = {
        "Passo CHARGE do pedido 1bc985ca-f05d-4902-b0ad-cb951d2db50d falhou",
        "rastro 5a73eeb248146a3853850cc8825ea9bf",
        "10000 eventos em 1798484388006 ms",
        "http://localhost:8081/internal/holds/12345678901-a"})
    void keepsWhatHelpsToInvestigate(String text) {
        assertThat(SafeText.mask(text)).isEqualTo(text);
    }

    @Test
    void stackTraceSaysTheTypeAndThePlaceButNotTheMessage() {
        var error = new IllegalStateException("conta de Ana", new IOException("cpf 52998224725"));

        assertThat(SafeText.stackTrace(error))
                .startsWith("java.lang.IllegalStateException\n\tat br.com.ingressos.telemetry.SafeTextTest.")
                .contains("Caused by: java.io.IOException\n")
                .doesNotContain("Ana", "52998224725");
    }

    @Test
    void stackTraceEndsWhenTheCausesGoInCircles() {
        var first = new IllegalStateException();
        first.initCause(new IllegalArgumentException(first));

        assertThat(SafeText.stackTrace(first)).containsOnlyOnce("Caused by");
    }
}
