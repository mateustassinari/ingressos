package br.com.ingressos.principal.checkout.config;

import br.com.ingressos.principal.checkout.adapter.inventory.HttpHoldGateway;
import br.com.ingressos.principal.checkout.application.HoldGateway;
import br.com.ingressos.telemetry.TracedHttp;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

/**
 * Liga a porta do Inventário ao cliente HTTP. A porta de pagamento ({@code api.PaymentGateway}) é
 * implementada pelo módulo de Pagamento.
 */
@Configuration(proxyBeanMethods = false)
class CheckoutConfig {

    /**
     * Cliente do Inventário com timeouts curtos: um Inventário lento não pode prender a requisição do
     * comprador. O passo que estourar o tempo é tentado de novo pela retomada.
     */
    @Bean
    HoldGateway holdGateway(TracedHttp http, @Value("${checkout.inventory.base-url}") String baseUrl,
            @Value("${checkout.inventory.connect-timeout}") Duration connectTimeout,
            @Value("${checkout.inventory.read-timeout}") Duration readTimeout) {
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        requests.setReadTimeout(readTimeout);
        return new HttpHoldGateway(http.toOurService("inventory").baseUrl(baseUrl).requestFactory(requests).build());
    }

}
