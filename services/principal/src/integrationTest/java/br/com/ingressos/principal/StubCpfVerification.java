package br.com.ingressos.principal;

import br.com.ingressos.principal.identity.application.CpfVerification;
import br.com.ingressos.principal.identity.application.CpfVerificationUnavailableException;
import br.com.ingressos.principal.identity.domain.Cpf;

/** Fornecedor do CPF para os testes: aprova por padrão, e o teste pode mandar recusar ou cair. */
public class StubCpfVerification implements CpfVerification {

    /** Como o fornecedor responde. */
    public enum Mode { APPROVE, REFUSE, DOWN }

    private volatile Mode mode = Mode.APPROVE;

    public void respondWith(Mode next) {
        mode = next;
    }

    @Override
    public boolean isRegular(Cpf cpf) {
        if (mode == Mode.DOWN) {
            throw new CpfVerificationUnavailableException();
        }
        return mode == Mode.APPROVE;
    }
}
