package br.com.ingressos.queue.config;

import static org.springframework.security.config.Customizer.withDefaults;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Quem pode chamar a Fila. O token de login é conferido aqui, sem consultar a Identidade a cada pedido (ADR 8):
 * só a chave pública dela é buscada, de tempos em tempos.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    /** O que a Identidade escreve no token de login. O da própria fila tem outro emissor e outro destino. */
    static final String IDENTITY_ISSUER = "ingressos-identity";
    static final String BUYER_AUDIENCE = "ingressos-buyer";

    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);
    private static final Duration KEYS_VALIDITY = Duration.ofMinutes(5);
    private static final Duration REFRESH_TIMEOUT = Duration.ofSeconds(5);
    /** A cópia é renovada este tempo antes de vencer, em segundo plano. */
    private static final Duration REFRESH_AHEAD = Duration.ofMinutes(1);
    /** Com a Identidade fora do ar, a última cópia vale por mais este tempo. Um token dura bem menos. */
    private static final Duration OUTAGE_TOLERANCE = Duration.ofHours(4);

    @Bean
    SecurityFilterChain api(HttpSecurity http, JsonMapper json) throws Exception {
        var loginRequired = loginRequired(json);
        return http
                .authorizeHttpRequests(routes -> routes
                        .requestMatchers(HttpMethod.GET, "/event-days/*/waiting-room", "/.well-known/queue-keys.json")
                        .permitAll()
                        // Só "no ar" e "pronto", para o balanceador. O resto do Actuator fica fechado.
                        .requestMatchers(HttpMethod.GET, "/actuator/health/liveness", "/actuator/health/readiness")
                        .permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server.jwt(withDefaults()).authenticationEntryPoint(loginRequired))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(loginRequired))
                .addFilterBefore(new KeysUnavailableFilter(json), BearerTokenAuthenticationFilter.class)
                // Sem sessão nem cookie: cada pedido traz o token no cabeçalho, e o CSRF não se aplica.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }

    /** As chaves públicas da Identidade, em memória. Uma chave desconhecida provoca uma busca, com limite de ritmo. */
    @Bean
    JWKSource<SecurityContext> identityKeys(@Value("${queue.identity.keys-url}") URI url) throws IOException {
        URL address = url.toURL();
        return JWKSourceBuilder.<SecurityContext>create(address)
                .cache(KEYS_VALIDITY.toMillis(), REFRESH_TIMEOUT.toMillis())
                .refreshAheadCache(REFRESH_AHEAD.toMillis(), true)
                .outageTolerant(OUTAGE_TOLERANCE.toMillis())
                .retrying(true)
                .build();
    }

    /** Assinatura, emissor, destino e validade. O algoritmo é sempre ES256, seja qual for o escrito no token. */
    @Bean
    JwtDecoder accessTokenDecoder(JWKSource<SecurityContext> identityKeys, Clock clock) {
        var processor = new DefaultJWTProcessor<SecurityContext>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.ES256, identityKeys));
        // A validade fica com o Spring, que usa o relógio injetado.
        processor.setJWTClaimsSetVerifier((claims, context) -> { });
        var decoder = new NimbusJwtDecoder(processor);
        var timestamps = new JwtTimestampValidator(CLOCK_SKEW);
        timestamps.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
                new JwtIssuerValidator(IDENTITY_ISSUER),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        audience -> audience != null && audience.contains(BUYER_AUDIENCE)),
                new JwtClaimValidator<Object>(JwtClaimNames.EXP, expiration -> expiration != null)));
        return decoder;
    }

    private static AuthenticationEntryPoint loginRequired(JsonMapper json) {
        var standard = new BearerTokenAuthenticationEntryPoint();
        return (request, response, exception) -> {
            standard.commence(request, response, exception);
            write(response, json, HttpStatus.UNAUTHORIZED, "Login necessário",
                    "Faça login e envie o token no cabeçalho Authorization.");
        };
    }

    /**
     * Sem nenhuma cópia das chaves (a Fila subiu com a Identidade fora do ar), o token não pode ser conferido: a
     * resposta é "tente de novo", e não "faça login".
     */
    private static final class KeysUnavailableFilter extends OncePerRequestFilter {

        private final JsonMapper json;

        KeysUnavailableFilter(JsonMapper json) {
            this.json = json;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            try {
                chain.doFilter(request, response);
            } catch (AuthenticationServiceException e) {
                logger.warn("Não foi possível conferir o token de login: " + e.getMessage());
                write(response, json, HttpStatus.SERVICE_UNAVAILABLE, "Login indisponível",
                        "Não foi possível conferir o seu login agora. Tente de novo em instantes.");
            }
        }
    }

    private static void write(HttpServletResponse response, JsonMapper json, HttpStatus status, String title,
            String detail) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8);
        response.getWriter().write(json.writeValueAsString(problem));
    }
}
