package br.com.ingressos.queue.adapter.messaging;

import br.com.ingressos.queue.application.PspHealthService;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Lê o tópico do Pagamento. Só a queda e a volta do PSP interessam à Fila. */
@Component
class PaymentEventsListener {

    private final PspHealthService psp;
    private final JsonMapper json;

    PaymentEventsListener(PspHealthService psp, JsonMapper json) {
        this.psp = psp;
        this.json = json;
    }

    /** Só o campo que a Fila usa. Exemplo em {@code libs/testing}, {@code contracts/psp-health-changed.v1.json}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PspHealthChangedV1(@Nullable Boolean available) {
    }

    @KafkaListener(topics = "payment.events", groupId = "queue")
    void on(ConsumerRecord<String, String> record) {
        EventHeaders headers = EventHeaders.of(record);
        if (!"PspHealthChanged".equals(headers.type())) {
            return;
        }
        headers.requireVersion("1");
        Boolean available;
        try {
            available = json.readValue(record.value(), PspHealthChangedV1.class).available();
        } catch (JacksonException e) {
            throw new MalformedEventException("PspHealthChanged fora do contrato", e);
        }
        if (available == null) {
            throw new MalformedEventException("PspHealthChanged sem dizer se o PSP está no ar");
        }
        psp.changed(headers.id(), available);
    }
}
