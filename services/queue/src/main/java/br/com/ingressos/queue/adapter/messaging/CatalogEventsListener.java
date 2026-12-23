package br.com.ingressos.queue.adapter.messaging;

import br.com.ingressos.outbox.OutboxHeaders;
import br.com.ingressos.queue.application.WaitingRoomRegistration;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.WaitingRoom;
import br.com.ingressos.shared.DomainRuleViolation;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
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
        if (!"EventDayPublished".equals(header(record, OutboxHeaders.EVENT_TYPE))) {
            return;
        }
        if (!"1".equals(header(record, OutboxHeaders.EVENT_VERSION))) {
            throw new MalformedEventException(
                    "Versão de EventDayPublished não suportada: " + header(record, OutboxHeaders.EVENT_VERSION));
        }
        UUID eventId = eventId(record);
        WaitingRoom room;
        try {
            room = json.readValue(record.value(), EventDayPublishedV1.class).toRoom();
        } catch (JacksonException | DomainRuleViolation e) {
            throw new MalformedEventException("EventDayPublished fora do contrato", e);
        }
        rooms.register(eventId, room);
    }

    private static UUID eventId(ConsumerRecord<String, String> record) {
        String value = header(record, OutboxHeaders.EVENT_ID);
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new MalformedEventException("Cabeçalho event-id inválido: " + value, e);
        }
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        if (header == null) {
            throw new MalformedEventException("Mensagem sem o cabeçalho " + name);
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
