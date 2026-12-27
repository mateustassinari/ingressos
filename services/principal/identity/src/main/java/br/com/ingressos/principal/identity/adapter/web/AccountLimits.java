package br.com.ingressos.principal.identity.adapter.web;

import br.com.ingressos.principal.identity.application.InvalidCredentialsException;
import br.com.ingressos.ratelimit.ClientNetwork;
import br.com.ingressos.ratelimit.RateLimit;
import br.com.ingressos.ratelimit.RateLimiter;
import java.time.Duration;
import java.util.Locale;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Quantas contas criar e quantas senhas errar, antes de ter de esperar. */
@Component
class AccountLimits {

    private final RateLimiter limiter;
    private final RateLimit registrations;
    private final RateLimit wrongPasswords;
    private final RateLimit wrongPasswordsFromNetwork;

    AccountLimits(RateLimiter limiter, @Value("${identity.limits.registrations.limit}") int registrations,
            @Value("${identity.limits.registrations.window}") Duration registrationsWindow,
            @Value("${identity.limits.wrong-passwords.per-account}") int perAccount,
            @Value("${identity.limits.wrong-passwords.per-network}") int perNetwork,
            @Value("${identity.limits.wrong-passwords.window}") Duration wrongPasswordsWindow) {
        this.limiter = limiter;
        this.registrations = new RateLimit("registration", registrations, registrationsWindow);
        this.wrongPasswords = new RateLimit("wrong-password", perAccount, wrongPasswordsWindow);
        this.wrongPasswordsFromNetwork = new RateLimit("wrong-password-network", perNetwork, wrongPasswordsWindow);
    }

    void countRegistration(String address) {
        limiter.count(registrations, ClientNetwork.of(address));
    }

    /**
     * Faz o login contando só as senhas erradas. A tentativa é contada antes, e devolvida se a senha estava certa: se
     * fosse contada depois, mil tentativas ao mesmo tempo passariam todas.
     *
     * <p>A conta é contada junto com o endereço. Só pelo e-mail, qualquer um poderia errar a senha de outra pessoa de
     * propósito e deixá-la de fora na hora da venda.
     */
    <T> T countingWrongPasswords(String email, String address, Supplier<T> login) {
        String network = ClientNetwork.of(address);
        String accountFromNetwork = email.strip().toLowerCase(Locale.ROOT) + " " + network;
        limiter.count(wrongPasswordsFromNetwork, network);
        limiter.count(wrongPasswords, accountFromNetwork);
        T result;
        try {
            result = login.get();
        } catch (InvalidCredentialsException e) {
            throw e;
        } catch (RuntimeException e) {
            // Defeito nosso (o banco caiu, por exemplo): a pessoa não errou nada.
            limiter.giveBack(wrongPasswordsFromNetwork, network);
            limiter.giveBack(wrongPasswords, accountFromNetwork);
            throw e;
        }
        limiter.giveBack(wrongPasswordsFromNetwork, network);
        limiter.reset(wrongPasswords, accountFromNetwork);
        return result;
    }
}
