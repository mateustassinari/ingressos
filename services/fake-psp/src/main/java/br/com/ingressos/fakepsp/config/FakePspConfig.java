package br.com.ingressos.fakepsp.config;

import br.com.ingressos.fakepsp.adapter.webhook.HttpWebhookNotifier;
import br.com.ingressos.fakepsp.application.WebhookNotifier;
import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class FakePspConfig {

    /** O único relógio real do serviço. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Agenda os webhooks; cada envio roda numa virtual thread. */
    @Bean(destroyMethod = "shutdownNow")
    ScheduledExecutorService webhookScheduler() {
        return Executors.newScheduledThreadPool(1, Thread.ofVirtual().factory());
    }

    @Bean
    WebhookNotifier webhookNotifier(@Value("${fake-psp.webhook.url}") String url,
            @Value("${fake-psp.webhook.secret}") String secret, JsonMapper json, Clock clock) {
        return new HttpWebhookNotifier(RestClient.builder().baseUrl(url).build(), secret, json, clock);
    }
}
