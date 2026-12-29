package br.com.ingressos.queue.adapter.messaging;

import br.com.ingressos.queue.application.SoldOutService;
import br.com.ingressos.queue.domain.Availability;
import br.com.ingressos.queue.domain.EventDayId;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Lê o tópico do Inventário. Só o número de vagas interessa à Fila. */
@Component
class InventoryEventsListener {

    private final SoldOutService soldOut;
    private final JsonMapper json;

    InventoryEventsListener(SoldOutService soldOut, JsonMapper json) {
        this.soldOut = soldOut;
        this.json = json;
    }

    /** Exemplo em {@code libs/testing}, {@code contracts/availability-changed.v1.json}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AvailabilityChangedV1(@Nullable UUID eventDayId, @Nullable Long revision, @Nullable Integer available,
            @Nullable Integer mayReturn) {
    }

    /** Repetido ou atrasado não faz mal: o número do aviso diz qual é o mais novo. */
    @KafkaListener(topics = "inventory.events", groupId = "queue")
    void on(ConsumerRecord<String, String> record) {
        EventHeaders headers = EventHeaders.of(record);
        if (!"AvailabilityChanged".equals(headers.type())) {
            return;
        }
        headers.requireVersion("1");
        AvailabilityChangedV1 notice;
        try {
            notice = json.readValue(record.value(), AvailabilityChangedV1.class);
        } catch (JacksonException e) {
            throw new MalformedEventException("AvailabilityChanged fora do contrato", e);
        }
        if (notice.eventDayId() == null || notice.revision() == null || notice.available() == null
                || notice.mayReturn() == null || notice.available() < 0 || notice.mayReturn() < 0) {
            throw new MalformedEventException("AvailabilityChanged sem um campo obrigatório");
        }
        soldOut.availabilityChanged(new EventDayId(notice.eventDayId()), notice.revision(),
                new Availability(notice.available(), notice.mayReturn()));
    }
}
