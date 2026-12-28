package br.com.ingressos.telemetry;

import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/** O que entra nos rastros e nas métricas de todo serviço (ADR 15). Os valores estão em {@code telemetry.yml}. */
@AutoConfiguration
public class TelemetryAutoConfiguration {

    @Bean
    TracedHttp tracedHttp(ObservationRegistry observations) {
        return new TracedHttp(observations);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class WebConfiguration {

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
}
