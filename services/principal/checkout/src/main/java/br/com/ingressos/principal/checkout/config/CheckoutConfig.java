package br.com.ingressos.principal.checkout.config;

import br.com.ingressos.principal.checkout.adapter.inventory.HttpHoldGateway;
import br.com.ingressos.principal.checkout.adapter.payment.FakePaymentGateway;
import br.com.ingressos.principal.checkout.application.HoldGateway;
import br.com.ingressos.principal.checkout.application.PaymentGateway;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Liga as portas do Checkout aos adaptadores: o Inventário por HTTP e, por enquanto, o PSP falso. */
@Configuration(proxyBeanMethods = false)
class CheckoutConfig {

    /**
     * Cliente do Inventário com timeouts curtos: um Inventário lento não pode prender a requisição do
     * comprador. O passo que estourar o tempo é tentado de novo pela retomada.
     */
    @Bean
    HoldGateway holdGateway(@Value("${checkout.inventory.base-url}") String baseUrl,
            @Value("${checkout.inventory.connect-timeout}") Duration connectTimeout,
            @Value("${checkout.inventory.read-timeout}") Duration readTimeout) {
        var http = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(readTimeout);
        return new HttpHoldGateway(RestClient.builder().baseUrl(baseUrl).requestFactory(requests).build());
    }

    @Bean
    FakePaymentGateway paymentGateway(@Value("${checkout.fake-psp.outcome}") PaymentGateway.Result outcome) {
        return new FakePaymentGateway(outcome);
    }
}
