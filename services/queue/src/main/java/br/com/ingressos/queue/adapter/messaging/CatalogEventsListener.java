package br.com.ingressos.queue.adapter.messaging;

import br.com.ingressos.queue.application.WaitingRoomRegistration;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.WaitingRoom;
import br.com.ingressos.shared.DomainRuleViolation;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lê o tópico do catálogo. Só a publicação de sessão interessa à Fila: com ela, cria a sala de espera. Os
 * outros eventos são ignorados. As falhas seguem o {@code KafkaConfig}: novas tentativas e, depois, a DLQ.
 */
@Component
class CatalogEventsListener {

    private final WaitingRoomRegistration rooms;
    private final JsonMapper json;

    CatalogEventsListener(WaitingRoomRegistration rooms, JsonMapper json) {
        this.rooms = rooms;
        this.json = json;
    }

    /** Só os campos que a Fila usa. Exemplo em {@code libs/testing}, {@code contracts/event-day-published.v1.json}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EventDayPublishedV1(@Nullable UUID eventDayId, @Nullable Instant waitingRoomOpensAt,
            @Nullable Instant salesOpenAt) {

        WaitingRoom toRoom() {
            if (eventDayId == null || waitingRoomOpensAt == null || salesOpenAt == null) {
                throw new MalformedEventException("EventDayPublished sem um campo obrigatório");
            }
            return new WaitingRoom(new EventDayId(eventDayId), waitingRoomOpensAt, salesOpenAt);
        }
    }

    @KafkaListener(topics = "catalog.events", groupId = "queue")
    void on(ConsumerRecord<String, String> record) {
        EventHeaders headers = EventHeaders.of(record);
        if (!"EventDayPublished".equals(headers.type())) {
            return;
        }
        headers.requireVersion("1");
        WaitingRoom room;
        try {
            room = json.readValue(record.value(), EventDayPublishedV1.class).toRoom();
        } catch (JacksonException | DomainRuleViolation e) {
            throw new MalformedEventException("EventDayPublished fora do contrato", e);
        }
        rooms.register(headers.id(), room);
    }
}
