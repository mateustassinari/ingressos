package br.com.ingressos.demo.config;

import br.com.ingressos.demo.adapter.http.HttpCatalog;
import br.com.ingressos.demo.adapter.http.HttpInventory;
import br.com.ingressos.demo.adapter.http.SimulatedQueue;
import br.com.ingressos.demo.application.SaleDemo;
import java.net.http.HttpClient;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Liga a demonstração ao principal e às duas instalações do Inventário. */
@Configuration(proxyBeanMethods = false)
class DemoConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Uma thread virtual por comprador: 600 pedidos ao mesmo tempo custam pouca memória. */
    @Bean(destroyMethod = "close")
    ExecutorService demoExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    SimulatedQueue simulatedQueue(Clock clock) {
        return new SimulatedQueue(clock);
    }

    @Bean
    SaleDemo saleDemo(@Value("${demo.principal.base-url}") String principalUrl,
            @Value("${demo.inventory.base-url}") String inventoryUrl,
            @Value("${demo.naive-inventory.base-url}") String naiveUrl,
            @Value("${demo.http.read-timeout}") Duration readTimeout,
            @Value("${demo.buyers}") int buyers,
            @Value("${demo.stock-timeout}") Duration stockTimeout,
            @Value("${demo.tier-scene.gap-between-buyers}") Duration gap,
            Clock clock, SimulatedQueue queue, ExecutorService demoExecutor) {
        // Um cliente HTTP só, com conexões reaproveitadas, para os três serviços.
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).executor(demoExecutor).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(readTimeout);
        return new SaleDemo(
                new HttpCatalog(RestClient.builder().baseUrl(principalUrl).requestFactory(requests).build(), clock),
                new HttpInventory(RestClient.builder().baseUrl(inventoryUrl).requestFactory(requests).build(), queue),
                new HttpInventory(RestClient.builder().baseUrl(naiveUrl).requestFactory(requests).build(), queue),
                demoExecutor,
                new SaleDemo.Settings(buyers, stockTimeout, Duration.ofMillis(250), gap),
                new SecureRandom());
    }
}
