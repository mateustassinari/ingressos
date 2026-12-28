package br.com.ingressos.principal.payment.config;

import br.com.ingressos.outbox.ProcessedEvents;
import br.com.ingressos.principal.payment.adapter.psp.CircuitBreakerPspClient;
import br.com.ingressos.principal.payment.adapter.psp.HttpPspClient;
import br.com.ingressos.principal.payment.adapter.web.WebhookSignatureVerifier;
import br.com.ingressos.principal.payment.application.PaymentEventPublisher;
import br.com.ingressos.principal.payment.application.PspCircuit;
import br.com.ingressos.principal.payment.application.PspHealth;
import br.com.ingressos.principal.payment.application.PspHealthMonitor;
import br.com.ingressos.telemetry.TracedHttp;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Liga o módulo de Pagamento ao PSP: cliente HTTP, segredo do webhook e o registro de avisos tratados. */
@Configuration(proxyBeanMethods = false)
class PaymentConfig {

    /** Timeouts curtos: um PSP lento não pode prender a requisição do comprador; a saga tenta de novo. */
    @Bean
    CircuitBreakerPspClient pspClient(TracedHttp http, @Value("${payment.psp.base-url}") String baseUrl,
            @Value("${payment.psp.connect-timeout}") Duration connectTimeout,
            @Value("${payment.psp.read-timeout}") Duration readTimeout,
            @Value("${payment.psp.circuit-breaker.window}") Duration window,
            @Value("${payment.psp.circuit-breaker.minimum-calls}") int minimumCalls,
            @Value("${payment.psp.circuit-breaker.failure-percentage}") int failurePercentage, Clock clock) {
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        requests.setReadTimeout(readTimeout);
        var psp = new HttpPspClient(http.toOutsider("psp").baseUrl(baseUrl).requestFactory(requests).build());
        return new CircuitBreakerPspClient(psp, psp::ping,
                new CircuitBreakerPspClient.Opening(window, minimumCalls, failurePercentage), clock);
    }

    @Bean
    PspHealthMonitor pspHealthMonitor(PspCircuit circuit, PspHealth health, PaymentEventPublisher events,
            TransactionOperations transactions, Clock clock,
            @Value("${payment.psp.health.probe-interval}") Duration interval,
            @Value("${payment.psp.health.successes-to-close}") int successes) {
        return new PspHealthMonitor(circuit, health, events, transactions, clock,
                new PspHealthMonitor.Probing(interval, successes));
    }

    @Bean
    WebhookSignatureVerifier webhookSignatureVerifier(@Value("${payment.psp.webhook-secret}") String secret,
            @Value("${payment.psp.webhook-tolerance}") Duration tolerance, Clock clock) {
        return new WebhookSignatureVerifier(secret, tolerance, clock);
    }

    @Bean
    ProcessedEvents processedWebhooks(JdbcClient jdbc, Clock clock) {
        return new ProcessedEvents(jdbc, "payment.processed_event", clock);
    }
}
