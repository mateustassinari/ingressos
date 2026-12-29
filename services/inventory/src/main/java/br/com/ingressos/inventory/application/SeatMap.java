package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.shared.Money;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Retrato do estoque de uma sessão: cada assento com o seu estado e cada setor com os seus lotes.
 * Só leitura, para acompanhar a venda; nenhuma decisão de reserva passa por aqui.
 */
public record SeatMap(EventDayId eventDayId, List<Section> sections) {

    /**
     * Um setor. {@code currentTier} é a posição do lote vigente em {@code tiers}, e {@code takenInTier},
     * quantas vagas dele já foram entregues. {@code available}: quantas vagas o setor tem livres agora. Na pista, {@code seats} fica vazio.
     */
    public record Section(String name, String mode, int capacity, int currentTier, int takenInTier,
            int available, List<Tier> tiers, List<Seat> seats) {
    }

    /** Um lote do setor. {@code maxQuantity} nulo: não acaba por quantidade. {@code availableUntil} nulo: nem por data. */
    public record Tier(String name, Money price, @Nullable Integer maxQuantity, @Nullable Instant availableUntil) {
    }

    /**
     * Um assento. {@code status}: FREE, HELD ou SOLD. {@code activeHolds}: quantas reservas ainda valendo
     * (ativas, aguardando confirmação ou confirmadas) incluem este assento; mais de uma é assento duplicado.
     * {@code returned}: o assento está livre, mas já esteve numa reserva que venceu ou foi liberada.
     */
    public record Seat(SeatLabel label, String status, int activeHolds, boolean returned) {
    }
}
