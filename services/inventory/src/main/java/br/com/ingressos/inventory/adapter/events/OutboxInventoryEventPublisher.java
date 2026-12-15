package br.com.ingressos.inventory.adapter.events;

import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldAwaitingConfirmationV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldConfirmedV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldCreatedV2;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldExpiredV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldReleasedV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.PriceTierAdvancedV1;
import br.com.ingressos.inventory.application.InventoryEventPublisher;
import br.com.ingressos.inventory.domain.HoldAwaitingConfirmation;
import br.com.ingressos.inventory.domain.HoldConfirmed;
import br.com.ingressos.inventory.domain.HoldCreated;
import br.com.ingressos.inventory.domain.HoldExpired;
import br.com.ingressos.inventory.domain.HoldReleased;
import br.com.ingressos.inventory.domain.PriceTierAdvanced;
import br.com.ingressos.inventory.domain.InventoryDomainEvent;
import br.com.ingressos.outbox.OutboxWriter;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Grava os eventos do Inventário no outbox, na mesma transação da mudança no estoque. O publicador os
 * envia depois ao tópico {@value #TOPIC}, com a sessão como chave.
 */
@Component
class OutboxInventoryEventPublisher implements InventoryEventPublisher {

    static final String TOPIC = "inventory.events";

    private final OutboxWriter outbox;
    private final JsonMapper json;

    OutboxInventoryEventPublisher(OutboxWriter outbox, JsonMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    @Override
    public void publish(InventoryDomainEvent event) {
        Versioned message = switch (event) {
            case HoldCreated e -> new Versioned(2, HoldCreatedV2.of(e));
            case HoldAwaitingConfirmation e -> new Versioned(1, HoldAwaitingConfirmationV1.of(e));
            case HoldConfirmed e -> new Versioned(1, HoldConfirmedV1.of(e));
            case HoldReleased e -> new Versioned(1, HoldReleasedV1.of(e));
            case HoldExpired e -> new Versioned(1, HoldExpiredV1.of(e));
            case PriceTierAdvanced e -> new Versioned(1, PriceTierAdvancedV1.of(e));
        };
        outbox.append(TOPIC, event.eventDayId().value().toString(), event.getClass().getSimpleName(),
                message.version(), json.writeValueAsString(message.body()));
    }

    /** O JSON do evento e a versão do contrato dele, que vai no cabeçalho. */
    private record Versioned(int version, Object body) {
    }
}
