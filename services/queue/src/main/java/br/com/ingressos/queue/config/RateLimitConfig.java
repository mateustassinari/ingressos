package br.com.ingressos.queue.config;

import br.com.ingressos.ratelimit.RateLimit;
import br.com.ingressos.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/** O limite por conta: quantas vezes uma conta pode entrar, consultar e confirmar. */
@Configuration(proxyBeanMethods = false)
class RateLimitConfig {

    @Bean
    RateLimiter rateLimiter(StringRedisTemplate redis, Clock clock) {
        return new RateLimiter(redis, "queue", clock);
    }

    @Bean
    RateLimit accountLimit(@Value("${queue.limits.queue-position.limit}") int limit, @Value("${queue.limits.queue-position.window}") Duration window) {
        return new RateLimit("queue-position", limit, window);
    }
}
