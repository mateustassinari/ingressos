package br.com.ingressos.principal.identity.application;

import br.com.ingressos.principal.identity.domain.AccountId;
import java.time.Instant;

/** Porta: emite o token de quem acabou de fazer login. */
public interface AccessTokens {

    AccessToken issue(AccountId account);

    /** O token e quando ele vence. */
    record AccessToken(String value, Instant expiresAt) {

        /** Sem o token, que daria acesso à conta para quem lesse o log. */
        @Override
        public String toString() {
            return "AccessToken[expiresAt=" + expiresAt + "]";
        }
    }
}
