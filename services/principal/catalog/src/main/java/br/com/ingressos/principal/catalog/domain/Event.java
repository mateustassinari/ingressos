package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.OrganizationId;
import org.jspecify.annotations.Nullable;

/**
 * O guarda-chuva comercial (ex.: "Rock in Rio 2027"). Agregado: as mudanças de estado passam por aqui.
 *
 * <p>Toda sessão precisa de um evento aprovado pela plataforma antes de ser publicada.
 */
public final class Event {

    static final int MAX_NAME_LENGTH = 200;

    private final EventId id;
    private final OrganizationId organizationId;
    private String name;
    private EventStatus status;
    private @Nullable String rejectionReason;

    private Event(EventId id, OrganizationId organizationId, String name, EventStatus status,
            @Nullable String rejectionReason) {
        this.id = id;
        this.organizationId = organizationId;
        this.name = validName(name);
        this.status = status;
        this.rejectionReason = rejectionReason;
    }

    /** Novo evento, em rascunho: o produtor ainda pode editá-lo. */
    public static Event draft(EventId id, OrganizationId organizationId, String name) {
        return new Event(id, organizationId, name, EventStatus.DRAFT, null);
    }

    /** Reconstrói um evento já existente (ex.: lido do banco). Não gera eventos de domínio. */
    public static Event restore(EventId id, OrganizationId organizationId, String name, EventStatus status,
            @Nullable String rejectionReason) {
        return new Event(id, organizationId, name, status, rejectionReason);
    }

    public void rename(String newName) {
        requireStatus(EventStatus.DRAFT, "renomear");
        this.name = validName(newName);
    }

    /** O produtor envia para a plataforma analisar. Um motivo de recusa anterior deixa de valer. */
    public EventSubmitted submit() {
        requireStatus(EventStatus.DRAFT, "submeter");
        this.status = EventStatus.SUBMITTED;
        this.rejectionReason = null;
        return new EventSubmitted(id, organizationId);
    }

    /** A plataforma aprova: a partir daqui as sessões do evento podem ser publicadas. */
    public EventApproved approve() {
        requireStatus(EventStatus.SUBMITTED, "aprovar");
        this.status = EventStatus.APPROVED;
        return new EventApproved(id, organizationId);
    }

    /** A plataforma recusa: o evento volta a rascunho, com o motivo, para o produtor corrigir. */
    public void reject(String reason) {
        requireStatus(EventStatus.SUBMITTED, "recusar");
        if (reason.isBlank()) {
            throw new DomainRuleViolation("A recusa precisa de um motivo");
        }
        this.status = EventStatus.DRAFT;
        this.rejectionReason = reason.strip();
    }

    public boolean isApproved() {
        return status == EventStatus.APPROVED;
    }

    public EventId id() {
        return id;
    }

    public OrganizationId organizationId() {
        return organizationId;
    }

    public String name() {
        return name;
    }

    public EventStatus status() {
        return status;
    }

    public @Nullable String rejectionReason() {
        return rejectionReason;
    }

    private void requireStatus(EventStatus expected, String action) {
        if (status != expected) {
            throw new DomainRuleViolation(
                    "Não é possível " + action + " um evento em " + status + "; precisa estar em " + expected);
        }
    }

    private static String validName(String name) {
        String stripped = name.strip();
        if (stripped.isEmpty() || stripped.length() > MAX_NAME_LENGTH) {
            throw new DomainRuleViolation("O nome do evento precisa ter de 1 a " + MAX_NAME_LENGTH + " caracteres");
        }
        return stripped;
    }
}
