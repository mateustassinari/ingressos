package br.com.ingressos.principal.identity.adapter.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.principal.identity.domain.AccountId;
import br.com.ingressos.principal.identity.domain.Cpf;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CpfCipherTest {

    private static final byte[] OLD = "chave-antiga-de-teste-com-32-byt".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] NEW = "chave-nova-de-teste-com-32-bytes".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] LOOKUP = "chave-de-busca-de-teste-32-bytes".getBytes(StandardCharsets.US_ASCII);

    private final Cpf cpf = new Cpf("52998224725");
    private final AccountId account = AccountId.random();
    private final CpfCipher cipher = new CpfCipher("k1", Map.of("k1", OLD), LOOKUP);

    @Test
    void encryptedCpfIsReadBack() {
        var encrypted = cipher.encrypt(cpf, account);

        assertThat(cipher.decrypt(encrypted, account)).isEqualTo(cpf);
        assertThat(new String(encrypted.content(), StandardCharsets.ISO_8859_1)).doesNotContain(cpf.digits());
    }

    @Test
    void sameCpfEncryptsDifferentlyButHasTheSameLookupCode() {
        assertThat(cipher.encrypt(cpf, account).content()).isNotEqualTo(cipher.encrypt(cpf, account).content());
        assertThat(cipher.lookupCode(cpf)).isEqualTo(cipher.lookupCode(new Cpf("529.982.247-25")))
                .isNotEqualTo(cipher.lookupCode(new Cpf("11144477735")));
    }

    /** Trocada a chave, os CPFs antigos ainda abrem e os novos saem com a chave nova. */
    @Test
    void oldKeyStillOpensAfterTheActiveKeyChanges() {
        var before = cipher.encrypt(cpf, account);
        var rotated = new CpfCipher("k2", Map.of("k1", OLD, "k2", NEW), LOOKUP);

        assertThat(rotated.decrypt(before, account)).isEqualTo(cpf);
        assertThat(rotated.encrypt(cpf, account).keyId()).isEqualTo("k2");
        assertThat(rotated.lookupCode(cpf)).isEqualTo(cipher.lookupCode(cpf));
    }

    @Test
    void contentMovedToAnotherAccountOrChangedDoesNotOpen() {
        var encrypted = cipher.encrypt(cpf, account);
        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> cipher.decrypt(encrypted, AccountId.random()));

        encrypted.content()[20] ^= 1;
        assertThatExceptionOfType(IllegalStateException.class).isThrownBy(() -> cipher.decrypt(encrypted, account));
    }

    @Test
    void missingOrShortKeyIsRefused() {
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new CpfCipher("k2", Map.of("k1", OLD), LOOKUP));
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new CpfCipher("k1", Map.of("k1", new byte[16]), LOOKUP));
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new CpfCipher("k1", Map.of("k1", OLD), new byte[0]));
    }
}
