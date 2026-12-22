package br.com.ingressos.principal;

import br.com.ingressos.principal.identity.application.AccessTokens;
import br.com.ingressos.principal.identity.domain.AccountId;
import java.util.UUID;

/** Cabeçalho de um comprador logado, com um token de verdade. O pedido não consulta a conta: basta o id. */
public final class Login {

    private Login() {
    }

    public static String as(AccessTokens tokens, UUID account) {
        return "Bearer " + tokens.issue(new AccountId(account)).value();
    }
}
