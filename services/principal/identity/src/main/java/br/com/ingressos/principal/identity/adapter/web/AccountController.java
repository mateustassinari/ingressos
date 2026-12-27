package br.com.ingressos.principal.identity.adapter.web;

import br.com.ingressos.principal.identity.application.AccessTokens.AccessToken;
import br.com.ingressos.principal.identity.application.AccountService;
import br.com.ingressos.principal.identity.domain.Account;
import br.com.ingressos.principal.identity.domain.AccountId;
import br.com.ingressos.principal.identity.domain.Cpf;
import br.com.ingressos.principal.identity.domain.Email;
import br.com.ingressos.principal.identity.domain.Password;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Cadastro, login e os dados da própria conta. Nenhuma resposta traz o CPF inteiro. */
@RestController
class AccountController {

    private final AccountService accounts;
    private final AccountLimits limits;

    AccountController(AccountService accounts, AccountLimits limits) {
        this.accounts = accounts;
        this.limits = limits;
    }

    @PostMapping("/accounts")
    ResponseEntity<AccountResponse> register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request) {
        limits.countRegistration(request.getRemoteAddr());
        Account account = accounts.register(body.name(), new Email(body.email()), new Password(body.password()),
                new Cpf(body.cpf()));
        return ResponseEntity.created(URI.create("/accounts/me")).body(AccountResponse.from(account));
    }

    /** Devolve o token que vai no cabeçalho {@code Authorization: Bearer} dos outros pedidos. */
    @PostMapping("/accounts/login")
    ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        AccessToken token = limits.countingWrongPasswords(body.email(), request.getRemoteAddr(),
                () -> accounts.login(body.email(), body.password()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new TokenResponse(token.value(), "Bearer", token.expiresAt()));
    }

    /** A conta de quem está logado: o id vem do token, nunca do endereço. */
    @GetMapping("/accounts/me")
    AccountResponse me(Principal principal) {
        return AccountResponse.from(accounts.find(new AccountId(UUID.fromString(principal.getName()))));
    }

    record RegisterRequest(@NotNull String name, @NotNull String email, @NotNull String password,
            @NotNull String cpf) {

        /** Sem senha nem CPF: o Spring pode escrever o pedido no log. */
        @Override
        public String toString() {
            return "RegisterRequest[***]";
        }
    }

    record LoginRequest(@NotNull String email, @NotNull String password) {

        @Override
        public String toString() {
            return "LoginRequest[***]";
        }
    }

    record AccountResponse(UUID id, String name, String email, String cpf, Instant createdAt) {

        static AccountResponse from(Account account) {
            return new AccountResponse(account.id().value(), account.name(), account.email().value(),
                    account.cpf().masked(), account.createdAt());
        }
    }

    record TokenResponse(String accessToken, String tokenType, Instant expiresAt) {

        @Override
        public String toString() {
            return "TokenResponse[expiresAt=" + expiresAt + "]";
        }
    }
}
