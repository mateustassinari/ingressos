package br.com.ingressos.inventory.config;

import br.com.ingressos.ratelimit.RateLimit;
import br.com.ingressos.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/** O limite por conta: quantas reservas e desistências uma conta pode fazer. */
@Configuration(proxyBeanMethods = false)
class RateLimitConfig {

    @Bean
    RateLimiter rateLimiter(StringRedisTemplate redis, Clock clock) {
        return new RateLimiter(redis, "inventory", clock);
    }

    @Bean
    RateLimit accountLimit(@Value("${inventory.limits.holds.limit}") int limit, @Value("${inventory.limits.holds.window}") Duration window) {
        return new RateLimit("hold", limit, window);
    }
}
