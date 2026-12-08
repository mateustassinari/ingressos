package br.com.ingressos.principal.catalog.adapter.persistence;

import br.com.ingressos.principal.catalog.domain.Event;
import br.com.ingressos.principal.catalog.domain.EventId;
import br.com.ingressos.principal.catalog.domain.EventStatus;
import br.com.ingressos.shared.OrganizationId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

/**
 * Forma do evento no banco. Separada do agregado de propósito: o domínio não conhece JPA,
 * e a tabela pode mudar sem mexer nas regras.
 */
@Entity
@Table(name = "event", schema = "catalog")
class EventEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id")
    private UUID organizationId;

    private String name;

    @Enumerated(EnumType.STRING)
    private EventStatus status;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    /** Lock otimista: duas edições simultâneas do mesmo evento não se sobrescrevem; a segunda falha. */
    @Version
    private long version;

    protected EventEntity() {
    }

    EventEntity(UUID id) {
        this.id = id;
    }

    void copyFrom(Event event) {
        this.organizationId = event.organizationId().value();
        this.name = event.name();
        this.status = event.status();
        this.rejectionReason = event.rejectionReason();
    }

    Event toDomain() {
        return Event.restore(new EventId(id), new OrganizationId(organizationId), name, status, rejectionReason);
    }
}
