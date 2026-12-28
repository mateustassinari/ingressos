package br.com.ingressos.principal.payment.adapter.web;

import br.com.ingressos.outbox.ProcessedEvents;
import br.com.ingressos.principal.payment.application.PaymentResultService;
import br.com.ingressos.principal.payment.adapter.psp.HttpPspClient;
import br.com.ingressos.principal.payment.adapter.tracing.PaymentTraces;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Recebe o resultado das cobranças pendentes, enviado pelo PSP.
 *
 * <ol>
 *   <li>Confere a assinatura sobre o corpo exatamente como chegou (por isso o corpo é lido como texto).
 *       Assinatura inválida: 401.
 *   <li>O mesmo aviso recebido de novo (o PSP repete quando não recebe resposta) é ignorado pelo id do evento.
 *   <li>Avisa o Checkout. Se algo falhar, responde 500, e o PSP manda de novo; o evento só é marcado como
 *       tratado depois que deu certo.
 * </ol>
 */
@RestController
class PspWebhookController {

    static final String SIGNATURE_HEADER = "Psp-Signature";
    private static final String CONSUMER = "psp-webhook";

    private final WebhookSignatureVerifier signatures;
    private final PaymentResultService results;
    private final ProcessedEvents processed;
    private final TransactionOperations transactions;
    private final JsonMapper json;
    private final PaymentTraces traces;

    PspWebhookController(WebhookSignatureVerifier signatures, PaymentResultService results, ProcessedEvents processed,
            TransactionOperations transactions, JsonMapper json, PaymentTraces traces) {
        this.signatures = signatures;
        this.results = results;
        this.processed = processed;
        this.transactions = transactions;
        this.json = json;
        this.traces = traces;
    }

    @PostMapping("/payments/psp/webhook")
    ResponseEntity<Void> receive(@RequestHeader(name = SIGNATURE_HEADER, required = false) @Nullable String signature,
            @RequestBody String body) {
        if (signature == null || !signatures.isValid(signature, body)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        WebhookEvent event;
        try {
            event = json.readValue(body, WebhookEvent.class);
        } catch (JacksonException e) {
            return ResponseEntity.badRequest().build();
        }
        // O id do evento do PSP é texto; o registro de processados guarda UUID. O mesmo texto dá o mesmo UUID.
        UUID eventId = UUID.nameUUIDFromBytes(event.eventId().getBytes(StandardCharsets.UTF_8));
        if (alreadyProcessed(eventId)) {
            return ResponseEntity.ok().build();
        }
        traces.linkToOrder(event.paymentId());
        results.decided(event.paymentId(), HttpPspClient.status(event.status()));
        transactions.executeWithoutResult(status -> processed.markProcessed(CONSUMER, eventId));
        return ResponseEntity.ok().build();
    }

    private boolean alreadyProcessed(UUID eventId) {
        Boolean found = transactions.execute(status -> processed.isProcessed(CONSUMER, eventId));
        return Boolean.TRUE.equals(found);
    }

    /** O corpo do webhook do PSP. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WebhookEvent(String eventId, String paymentId, String status) {
    }
}
