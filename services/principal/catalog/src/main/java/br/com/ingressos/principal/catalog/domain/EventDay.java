package br.com.ingressos.principal.catalog.domain;

import br.com.ingressos.shared.DomainRuleViolation;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Sessão: uma data e horário de um evento, com seus setores e lotes. Agregado próprio, separado do
 * {@link Event}: um festival tem várias sessões, e cada uma é montada e publicada no seu tempo.
 */
public final class EventDay {

    private final EventDayId id;
    private final EventId eventId;
    private final Instant startsAt;
    private final List<Section> sections;
    private EventDayStatus status;
    private @Nullable SaleSchedule schedule;

    private EventDay(EventDayId id, EventId eventId, Instant startsAt, List<Section> sections,
            EventDayStatus status, @Nullable SaleSchedule schedule) {
        this.id = id;
        this.eventId = eventId;
        this.startsAt = startsAt;
        this.sections = new ArrayList<>(sections);
        this.status = status;
        this.schedule = schedule;
    }

    public static EventDay draft(EventDayId id, EventId eventId, Instant startsAt) {
        return new EventDay(id, eventId, startsAt, List.of(), EventDayStatus.DRAFT, null);
    }

    /** Reconstrói uma sessão já existente (ex.: lida do banco). Não gera eventos de domínio. */
    public static EventDay restore(EventDayId id, EventId eventId, Instant startsAt, List<Section> sections,
            EventDayStatus status, @Nullable SaleSchedule schedule) {
        if ((status == EventDayStatus.PUBLISHED) != (schedule != null)) {
            throw new IllegalStateException("Sessão " + id.value() + ": agenda de venda inconsistente com o status");
        }
        return new EventDay(id, eventId, startsAt, sections, status, schedule);
    }

    public void addSection(Section section) {
        requireDraft("adicionar setor");
        if (findSection(section.name()) != null) {
            throw new DomainRuleViolation("Já existe um setor " + section.name() + " nesta sessão");
        }
        sections.add(section);
    }

    public void removeSection(String name) {
        requireDraft("remover setor");
        Section section = findSection(name);
        if (section == null) {
            throw new DomainRuleViolation("Não existe setor " + name + " nesta sessão");
        }
        sections.remove(section);
    }

    /**
     * Agenda a venda. Depois disso a configuração fica congelada.
     *
     * @param event o evento desta sessão, que precisa estar aprovado
     * @param now o instante atual, vindo do relógio injetado
     */
    public EventDayPublished publish(Event event, SaleSchedule schedule, Instant now) {
        requireDraft("publicar");
        if (!event.id().equals(eventId)) {
            throw new DomainRuleViolation("O evento informado não é o desta sessão");
        }
        if (!event.isApproved()) {
            throw new DomainRuleViolation("A sessão só pode ser publicada com o evento aprovado");
        }
        if (sections.isEmpty()) {
            throw new DomainRuleViolation("A sessão precisa de ao menos um setor");
        }
        if (!schedule.waitingRoomOpensAt().isAfter(now)) {
            throw new DomainRuleViolation("A sala de espera precisa abrir no futuro");
        }
        if (!schedule.salesOpenAt().isBefore(startsAt)) {
            throw new DomainRuleViolation("A venda precisa abrir antes do início da sessão");
        }
        for (Section section : sections) {
            for (PriceTier tier : section.priceTiers()) {
                Instant until = tier.availableUntil();
                if (until != null && (!until.isAfter(schedule.salesOpenAt()) || !until.isBefore(startsAt))) {
                    throw new DomainRuleViolation("A data de virada do lote " + tier.name() + " (setor "
                            + section.name() + ") precisa ficar entre a abertura da venda e o início da sessão");
                }
            }
        }
        this.status = EventDayStatus.PUBLISHED;
        this.schedule = schedule;
        return new EventDayPublished(id, eventId, startsAt, schedule, sections);
    }

    public EventDayId id() {
        return id;
    }

    public EventId eventId() {
        return eventId;
    }

    public Instant startsAt() {
        return startsAt;
    }

    public List<Section> sections() {
        return List.copyOf(sections);
    }

    public EventDayStatus status() {
        return status;
    }

    public @Nullable SaleSchedule schedule() {
        return schedule;
    }

    private @Nullable Section findSection(String name) {
        String stripped = name.strip();
        return sections.stream().filter(s -> s.name().equalsIgnoreCase(stripped)).findFirst().orElse(null);
    }

    private void requireDraft(String action) {
        if (status != EventDayStatus.DRAFT) {
            throw new DomainRuleViolation("Não é possível " + action + ": a sessão já foi publicada");
        }
    }
}
