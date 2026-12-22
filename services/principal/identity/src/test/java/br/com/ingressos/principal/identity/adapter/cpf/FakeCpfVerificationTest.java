package br.com.ingressos.principal.identity.adapter.cpf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import br.com.ingressos.principal.identity.application.CpfVerificationUnavailableException;
import br.com.ingressos.principal.identity.domain.Cpf;
import org.junit.jupiter.api.Test;

class FakeCpfVerificationTest {

    @Test
    void refusesCpfsStartingWith999AndApprovesTheOthers() {
        var fake = new FakeCpfVerification(true);

        assertThat(fake.isRegular(new Cpf("52998224725"))).isTrue();
        assertThat(fake.isRegular(new Cpf("99900000188"))).isFalse();
    }

    @Test
    void canBeTakenDown() {
        assertThatExceptionOfType(CpfVerificationUnavailableException.class)
                .isThrownBy(() -> new FakeCpfVerification(false).isRegular(new Cpf("52998224725")));
    }
}
