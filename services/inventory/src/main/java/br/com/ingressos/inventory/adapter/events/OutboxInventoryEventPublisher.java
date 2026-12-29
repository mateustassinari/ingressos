package br.com.ingressos.inventory.adapter.events;

import br.com.ingressos.inventory.adapter.events.InventoryMessages.AvailabilityChangedV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldAwaitingConfirmationV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldConfirmedV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldCreatedV2;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldExpiredV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.HoldReleasedV1;
import br.com.ingressos.inventory.adapter.events.InventoryMessages.PriceTierAdvancedV1;
import br.com.ingressos.inventory.application.ChangedEventDays;
import br.com.ingressos.inventory.application.InventoryEventPublisher;
import br.com.ingressos.inventory.domain.AvailabilityChanged;
import br.com.ingressos.inventory.domain.HoldAwaitingConfirmation;
import br.com.ingressos.inventory.domain.HoldConfirmed;
import br.com.ingressos.inventory.domain.HoldCreated;
import br.com.ingressos.inventory.domain.HoldExpired;
import br.com.ingressos.inventory.domain.HoldReleased;
import br.com.ingressos.inventory.domain.PriceTierAdvanced;
import br.com.ingressos.inventory.domain.InventoryDomainEvent;
import br.com.ingressos.outbox.OutboxWriter;
import br.com.ingressos.telemetry.CommittedMetrics;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Grava os eventos do Inventário no outbox, na mesma transação da mudança no estoque. O publicador os
 * envia depois ao tópico {@value #TOPIC}, com a sessão como chave.
 */
@Component
class OutboxInventoryEventPublisher implements InventoryEventPublisher {

    static final String TOPIC = "inventory.events";

    private final ChangedEventDays changed;
    private final OutboxWriter outbox;
    private final JsonMapper json;
    private final CommittedMetrics.Count created;
    private final CommittedMetrics.Count confirmed;
    private final CommittedMetrics.Count expired;
    private final CommittedMetrics.Count tierAdvances;
    private final Map<HoldReleased.Reason, CommittedMetrics.Count> released = new EnumMap<>(HoldReleased.Reason.class);
    private final CommittedMetrics.Count seatsReserved;
    private final CommittedMetrics.Count seatsSold;

    OutboxInventoryEventPublisher(OutboxWriter outbox, JsonMapper json, CommittedMetrics metrics,
            ChangedEventDays changed) {
        this.changed = changed;
        this.outbox = outbox;
        this.json = json;
        this.created = metrics.count("ingressos.holds", "outcome", "CREATED");
        this.confirmed = metrics.count("ingressos.holds", "outcome", "CONFIRMED");
        this.expired = metrics.count("ingressos.holds", "outcome", "EXPIRED");
        for (var reason : HoldReleased.Reason.values()) {
            released.put(reason, metrics.count("ingressos.holds", "outcome", reason.name()));
        }
        this.tierAdvances = metrics.count("ingressos.price.tier.advances");
        this.seatsReserved = metrics.count("ingressos.seats.reserved");
        this.seatsSold = metrics.count("ingressos.seats.sold");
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
            case AvailabilityChanged e -> new Versioned(1, AvailabilityChangedV1.of(e));
        };
        outbox.append(TOPIC, event.eventDayId().value().toString(), event.getClass().getSimpleName(),
                message.version(), json.writeValueAsString(message.body()));
        count(event);
        if (!(event instanceof AvailabilityChanged)) {
            changed.addAfterCommit(event.eventDayId());
        }
    }

    private void count(InventoryDomainEvent event) {
        switch (event) {
            case HoldCreated e -> {
                created.add();
                seatsReserved.add(e.quantity());
            }
            case HoldConfirmed e -> {
                confirmed.add();
                seatsSold.add(e.quantity());
            }
            case HoldReleased e -> Objects.requireNonNull(released.get(e.reason())).add();
            case HoldExpired e -> expired.add();
            case PriceTierAdvanced e -> tierAdvances.add();
            case HoldAwaitingConfirmation e -> {
                // O pagamento começou: ainda não é um resultado.
            }
            case AvailabilityChanged e -> {
                // Só um retrato das vagas: a tela já o lê do banco.
            }
        }
    }

    /** O JSON do evento e a versão do contrato dele, que vai no cabeçalho. */
    private record Versioned(int version, Object body) {
    }
}
