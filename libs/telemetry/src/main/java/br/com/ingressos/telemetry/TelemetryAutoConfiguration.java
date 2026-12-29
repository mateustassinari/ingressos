package br.com.ingressos.telemetry;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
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

    @Bean
    CommittedMetrics committedMetrics(MeterRegistry registry) {
        return new CommittedMetrics(registry);
    }

    /** Todo exportador de rastros, inclusive um que alguém acrescente depois, passa pelo filtro. */
    @Bean
    static BeanPostProcessor safeSpanExporters() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof SpanExporter exporter ? new SafeSpanExporter(exporter) : bean;
            }
        };
    }

    @Bean
    @ConditionalOnBooleanProperty("management.logging.export.enabled")
    LogShipping logShipping(OpenTelemetry telemetry) {
        return new LogShipping(telemetry);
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
