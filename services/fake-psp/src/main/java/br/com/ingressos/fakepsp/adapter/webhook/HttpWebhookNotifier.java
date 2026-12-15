package br.com.ingressos.fakepsp.adapter.webhook;

import br.com.ingressos.fakepsp.application.WebhookNotifier;
import br.com.ingressos.fakepsp.domain.Charge;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Envia o webhook assinado. Uma tentativa só: um PSP de verdade tentaria de novo por horas, mas aqui a
 * falha é útil, porque é o que a consulta do cliente precisa cobrir.
 */
public class HttpWebhookNotifier implements WebhookNotifier {

    private static final Logger log = LoggerFactory.getLogger(HttpWebhookNotifier.class);

    private final RestClient client;
    private final String secret;
    private final JsonMapper json;
    private final Clock clock;

    public HttpWebhookNotifier(RestClient client, String secret, JsonMapper json, Clock clock) {
        if (secret.isBlank()) {
            throw new IllegalArgumentException(
                    "Segredo do webhook vazio: defina PSP_WEBHOOK_SECRET (na máquina local, use o perfil dev)");
        }
        this.client = client;
        this.secret = secret;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public void send(Charge decided) {
        String body = json.writeValueAsString(new WebhookEvent("evt_" + UUID.randomUUID(), decided.id(),
                decided.reference(), decided.status().name()));
        String signature = WebhookSignature.header(secret, clock.instant().getEpochSecond(), body);
        try {
            client.post()
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(WebhookSignature.HEADER, signature)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Webhook da cobrança {} enviado ({})", decided.id(), decided.status());
        } catch (RestClientException e) {
            log.warn("Webhook da cobrança {} falhou: {}", decided.id(), e.getMessage());
        }
    }

    /** O corpo do webhook. {@code reference} é o que o cliente mandou na cobrança. */
    record WebhookEvent(String eventId, String paymentId, String reference, String status) {
    }
}
