package br.com.ingressos.principal.config;

import io.micrometer.observation.ObservationPredicate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/** O que entra nos rastros e nas métricas (ADR 15). */
@Configuration(proxyBeanMethods = false)
class TelemetryConfig {

    /** O balanceador pergunta se o serviço está pronto a cada poucos segundos: não é uso do sistema. */
    @Bean
    ObservationPredicate withoutHealthChecks() {
        return (name, context) -> {
            if (!(context instanceof ServerRequestObservationContext server)) {
                return true;
            }
            var request = server.getCarrier();
            return request == null || !request.getRequestURI().startsWith("/actuator/");
        };
    }
}
