package br.com.ingressos.principal.catalog.adapter.events;

import br.com.ingressos.outbox.OutboxWriter;
import br.com.ingressos.principal.catalog.adapter.events.CatalogMessages.EventApprovedV1;
import br.com.ingressos.principal.catalog.adapter.events.CatalogMessages.EventDayPublishedV1;
import br.com.ingressos.principal.catalog.adapter.events.CatalogMessages.EventSubmittedV1;
import br.com.ingressos.principal.catalog.application.CatalogEventPublisher;
import br.com.ingressos.principal.catalog.domain.CatalogDomainEvent;
import br.com.ingressos.principal.catalog.domain.EventApproved;
import br.com.ingressos.principal.catalog.domain.EventDayPublished;
import br.com.ingressos.principal.catalog.domain.EventSubmitted;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Grava os eventos do catálogo no outbox, na mesma transação do caso de uso. O publicador do
 * principal os envia depois ao tópico {@value #TOPIC}.
 */
@Component
class OutboxCatalogEventPublisher implements CatalogEventPublisher {

    static final String TOPIC = "catalog.events";
    private static final int VERSION = 1;

    private final OutboxWriter outbox;
    private final JsonMapper json;

    OutboxCatalogEventPublisher(OutboxWriter outbox, JsonMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    /**
     * A chave é o id do evento, ou o da sessão quando o fato é dela: os fatos de uma mesma sessão
     * chegam em ordem para quem consome.
     */
    @Override
    public void publish(CatalogDomainEvent event) {
        switch (event) {
            case EventSubmitted e -> append(e.eventId().value().toString(), "EventSubmitted", EventSubmittedV1.of(e));
            case EventApproved e -> append(e.eventId().value().toString(), "EventApproved", EventApprovedV1.of(e));
            case EventDayPublished e ->
                    append(e.eventDayId().value().toString(), "EventDayPublished", EventDayPublishedV1.of(e));
        }
    }

    private void append(String key, String type, Object message) {
        outbox.append(TOPIC, key, type, VERSION, json.writeValueAsString(message));
    }
}
