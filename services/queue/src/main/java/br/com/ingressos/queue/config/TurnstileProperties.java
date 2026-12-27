package br.com.ingressos.queue.config;

import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cloudflare Turnstile (ADR 7). Só é usado, e só é conferido, com {@code provider: turnstile}.
 *
 * @param url onde a Cloudflare confere os tokens
 * @param secretKey a chave secreta; sem valor padrão
 * @param hostnames os endereços do site em que a página roda; sem valor padrão
 * @param timeout quanto esperar por cada uma das duas tentativas
 * @param circuitBreaker quando parar de perguntar, e por quanto tempo
 */
@ConfigurationProperties("queue.human-verification.turnstile")
record TurnstileProperties(URI url, String secretKey, Set<String> hostnames, Duration timeout, Breaker circuitBreaker) {

    /** As chaves públicas de teste da Cloudflare: uma delas aprova qualquer token. */
    private static final Pattern TEST_KEY = Pattern.compile("[123]x0{20,}.*");

    /**
     * @param window a janela de tempo observada
     * @param minimumCalls com menos chamadas que isso na janela, nunca abre
     * @param failurePercentage a partir de que porcentagem de falhas abre
     * @param openFor quanto tempo fica sem perguntar, antes de testar de novo
     */
    record Breaker(Duration window, int minimumCalls, int failurePercentage, Duration openFor) {
    }

    /** @throws IllegalArgumentException se falta algo, ou se a sala ficaria aberta a robôs */
    void validate(boolean local) {
        if (secretKey.isBlank()) {
            throw new IllegalArgumentException("Chave secreta do Turnstile vazia: defina TURNSTILE_SECRET_KEY");
        }
        if (hostnames.isEmpty()) {
            throw new IllegalArgumentException(
                    "Endereços do site vazios: defina TURNSTILE_HOSTNAMES, separados por vírgula");
        }
        if (!local && TEST_KEY.matcher(secretKey).matches()) {
            throw new IllegalArgumentException(
                    "TURNSTILE_SECRET_KEY é uma chave de teste da Cloudflare, que só vale no perfil dev");
        }
    }

    @Override
    public String toString() {
        return "TurnstileProperties[url=" + url + ", hostnames=" + hostnames + "]";
    }
}
