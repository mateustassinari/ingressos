package br.com.ingressos.inventory.domain;

/**
 * Quantas vagas a sessão tem agora, em todos os setores.
 *
 * @param revision cresce a cada aviso da mesma sessão
 * @param available vagas livres
 * @param mayReturn vagas reservadas e ainda não pagas: podem voltar a ficar livres
 */
public record AvailabilityChanged(EventDayId eventDayId, long revision, int available, int mayReturn)
        implements InventoryDomainEvent {
}
