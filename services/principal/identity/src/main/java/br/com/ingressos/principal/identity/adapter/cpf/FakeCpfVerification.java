package br.com.ingressos.principal.identity.adapter.cpf;

import br.com.ingressos.principal.identity.application.CpfVerification;
import br.com.ingressos.principal.identity.application.CpfVerificationUnavailableException;
import br.com.ingressos.principal.identity.domain.Cpf;

/**
 * Fornecedor falso: não consulta base nenhuma. Recusa os CPFs que começam com {@code 999}, para dar para
 * testar a recusa, aprova os outros e pode ser posto fora do ar pela configuração.
 */
public final class FakeCpfVerification implements CpfVerification {

    static final String REFUSED_PREFIX = "999";

    private final boolean available;

    public FakeCpfVerification(boolean available) {
        this.available = available;
    }

    @Override
    public boolean isRegular(Cpf cpf) {
        if (!available) {
            throw new CpfVerificationUnavailableException();
        }
        return !cpf.digits().startsWith(REFUSED_PREFIX);
    }
}
