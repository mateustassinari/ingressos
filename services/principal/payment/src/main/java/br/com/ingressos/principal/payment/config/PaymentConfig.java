package br.com.ingressos.principal.payment.config;

import br.com.ingressos.outbox.ProcessedEvents;
import br.com.ingressos.principal.payment.adapter.psp.HttpPspClient;
import br.com.ingressos.principal.payment.adapter.web.WebhookSignatureVerifier;
import br.com.ingressos.principal.payment.application.PspClient;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

/** Liga o módulo de Pagamento ao PSP: cliente HTTP, segredo do webhook e o registro de avisos tratados. */
@Configuration(proxyBeanMethods = false)
class PaymentConfig {

    /** Timeouts curtos: um PSP lento não pode prender a requisição do comprador; a saga tenta de novo. */
    @Bean
    PspClient pspClient(@Value("${payment.psp.base-url}") String baseUrl,
            @Value("${payment.psp.connect-timeout}") Duration connectTimeout,
            @Value("${payment.psp.read-timeout}") Duration readTimeout) {
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        requests.setReadTimeout(readTimeout);
        return new HttpPspClient(RestClient.builder().baseUrl(baseUrl).requestFactory(requests).build());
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
