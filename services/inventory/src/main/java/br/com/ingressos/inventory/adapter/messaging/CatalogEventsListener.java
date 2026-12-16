package br.com.ingressos.inventory.adapter.messaging;

import br.com.ingressos.inventory.application.PublishedEventDay;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.outbox.OutboxHeaders;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lê o tópico do catálogo. Só a publicação de sessão interessa ao Inventário: com ela, monta o estoque.
 * Os outros eventos do tópico são ignorados.
 *
 * <p>Falhas: uma mensagem ilegível vai direto para a DLQ; um erro ao gravar (banco fora, por exemplo)
 * é tentado de novo algumas vezes antes de ir para a DLQ. Nos dois casos, o consumidor segue para as
 * próximas mensagens ({@code KafkaConfig}).
 *
 * <p>O grupo de consumo vem de {@code inventory.catalog-events.group-id}: uma segunda instalação do
 * Inventário (o perfil {@code naive}) usa outro grupo e recebe todas as sessões também.
 */
@Component
class CatalogEventsListener {

    static final String TOPIC = "catalog.events";

    private final StockService stock;
    private final JsonMapper json;

    CatalogEventsListener(StockService stock, JsonMapper json) {
        this.stock = stock;
        this.json = json;
    }

    @KafkaListener(topics = TOPIC, groupId = "${inventory.catalog-events.group-id}")
    void on(ConsumerRecord<String, String> record) {
        if (!"EventDayPublished".equals(header(record, OutboxHeaders.EVENT_TYPE))) {
            return;
        }
        if (!"1".equals(header(record, OutboxHeaders.EVENT_VERSION))) {
            throw new MalformedEventException(
                    "Versão de EventDayPublished não suportada: " + header(record, OutboxHeaders.EVENT_VERSION));
        }
        UUID eventId = eventId(record);
        PublishedEventDay eventDay;
        try {
            eventDay = json.readValue(record.value(), EventDayPublishedV1.class).toStock();
        } catch (JacksonException | NullPointerException | IllegalArgumentException e) {
            // JSON inválido, ou um campo obrigatório faltando (lista nula vira NullPointerException).
            throw new MalformedEventException("EventDayPublished fora do contrato", e);
        }
        stock.register(eventId, eventDay);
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
