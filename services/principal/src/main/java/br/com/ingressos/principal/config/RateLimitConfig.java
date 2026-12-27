package br.com.ingressos.principal.config;

import br.com.ingressos.ratelimit.RateLimiter;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/** A contagem de pedidos no Redis, usada pelos módulos. */
@Configuration(proxyBeanMethods = false)
class RateLimitConfig {

    @Bean
    RateLimiter rateLimiter(StringRedisTemplate redis, Clock clock) {
        return new RateLimiter(redis, "principal", clock);
    }
}
