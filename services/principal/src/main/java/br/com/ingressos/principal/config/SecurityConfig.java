package br.com.ingressos.principal.config;

import static org.springframework.security.config.Customizer.withDefaults;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/**
 * Quem pode chamar o quê. O comprador vem do token de login (ADR 8), conferido aqui, sem consulta ao banco.
 * O que não está na lista de rotas abertas exige login: uma rota nova nasce fechada.
 */
@Configuration(proxyBeanMethods = false)
@OpenAPIDefinition(info = @Info(title = "Ingressos: principal", version = "v1"),
        security = @SecurityRequirement(name = "login"))
@SecurityScheme(name = "login", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
        description = "O accessToken devolvido por POST /accounts/login")
class SecurityConfig {

    @Bean
    SecurityFilterChain api(HttpSecurity http, JsonMapper json) throws Exception {
        var loginRequired = loginRequired(json);
        return http
                .authorizeHttpRequests(routes -> routes
                        .requestMatchers(HttpMethod.POST, "/accounts", "/accounts/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/.well-known/identity-keys.json").permitAll()
                        // Aberto até existirem os papéis das produtoras (Organizações).
                        .requestMatchers("/events/**", "/event-days/**").permitAll()
                        // O PSP não faz login: a assinatura do webhook diz que é ele.
                        .requestMatchers(HttpMethod.POST, "/payments/psp/webhook").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // Só "no ar" e "pronto", para o balanceador. O resto do Actuator fica fechado.
                        .requestMatchers(HttpMethod.GET, "/actuator/health/liveness", "/actuator/health/readiness")
                        .permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server.jwt(withDefaults()).authenticationEntryPoint(loginRequired))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(loginRequired))
                // Sem sessão nem cookie: cada pedido traz o token no cabeçalho. Por isso o CSRF, que explora o
                // cookie enviado sozinho pelo navegador, não se aplica.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }

    /** 401 no mesmo formato dos outros erros, sem dizer por que o token foi recusado. */
    private static AuthenticationEntryPoint loginRequired(JsonMapper json) {
        var standard = new BearerTokenAuthenticationEntryPoint();
        return (request, response, exception) -> {
            standard.commence(request, response, exception);
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                    "Faça login e envie o token no cabeçalho Authorization.");
            problem.setTitle("Login necessário");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8);
            response.getWriter().write(json.writeValueAsString(problem));
        };
    }
}
