package br.com.ingressos.ratelimit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Conta pedidos no Redis, para todas as instâncias de um serviço dividirem a mesma contagem.
 *
 * <p>A janela é fixa: começa no primeiro pedido e zera no fim. É simples e barata, com um limite conhecido: quem junta o
 * fim de uma janela com o começo da outra consegue, por um instante, o dobro.
 *
 * <p><b>Com o Redis fora do ar, tudo passa.</b> O limite é uma proteção a mais, e a venda não para por causa dela. Para a
 * queda também não atrasar cada pedido, só um por segundo tenta falar com o Redis; os outros nem tentam.
 */
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    private static final Duration RETRY_REDIS_AFTER = Duration.ofSeconds(1);

    /** Contar e pôr o prazo num passo só: separados, uma queda no meio deixaria uma contagem que nunca zera. */
    private static final RedisScript<Long> COUNT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
              redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            if count > tonumber(ARGV[2]) then
              return redis.call('PTTL', KEYS[1])
            end
            return -1
            """, Long.class);

    /** Só desconta de uma contagem que ainda existe: senão, criaria uma negativa e sem prazo. */
    private static final RedisScript<Long> GIVE_BACK = new DefaultRedisScript<>("""
            if tonumber(redis.call('GET', KEYS[1]) or '0') > 0 then
              return redis.call('DECR', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final String service;
    private final Clock clock;
    /** Nulo com o Redis no ar; numa queda, quando tentar de novo. */
    private final AtomicReference<@Nullable Instant> retryAt = new AtomicReference<>();

    /** @param service separa a contagem deste serviço das dos outros, que usam o mesmo Redis */
    public RateLimiter(StringRedisTemplate redis, String service, Clock clock) {
        this.redis = redis;
        this.service = service;
        this.clock = clock;
    }

    /**
     * Conta mais um pedido.
     *
     * @param who a conta, o endereço ou o que mais identificar quem pede
     * @throws TooManyRequestsException se passou do limite
     */
    public void count(RateLimit rule, String who) {
        Long waitMillis = ask(() -> redis.execute(COUNT, List.of(key(rule, who)),
                Long.toString(rule.window().toMillis()), Integer.toString(rule.limit())));
        if (waitMillis != null && waitMillis >= 0) {
            throw new TooManyRequestsException(Duration.ofMillis(waitMillis));
        }
    }

    /** Desconta um pedido já contado, que no fim não devia contar. */
    public void giveBack(RateLimit rule, String who) {
        ask(() -> redis.execute(GIVE_BACK, List.of(key(rule, who))));
    }

    /** Zera a contagem. */
    public void reset(RateLimit rule, String who) {
        ask(() -> redis.delete(key(rule, who)));
    }

    /** A resposta do Redis, ou nulo se ele está fora. */
    private <T> @Nullable T ask(Supplier<@Nullable T> question) {
        Instant now = clock.instant();
        Instant retry = retryAt.get();
        if (retry != null && (now.isBefore(retry) || !retryAt.compareAndSet(retry, now.plus(RETRY_REDIS_AFTER)))) {
            return null;
        }
        try {
            T answer = question.get();
            if (retry != null) {
                retryAt.set(null);
                log.info("O Redis voltou: os limites de pedidos valem de novo");
            }
            return answer;
        } catch (DataAccessException e) {
            if (retryAt.getAndSet(now.plus(RETRY_REDIS_AFTER)) == null) {
                log.error("O Redis está fora do ar: os pedidos passam sem limite até ele voltar", e);
            }
            return null;
        }
    }

    /** Quem pede vai como hash: pode ser um e-mail, e o Redis não precisa saber de quem. */
    private String key(RateLimit rule, String who) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(who.getBytes(StandardCharsets.UTF_8));
            return "rate-limit:" + service + ":" + rule.name() + ":" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Todo Java traz o SHA-256", e);
        }
    }
}
