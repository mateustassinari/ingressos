package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.inventory.domain.HoldStatus;
import br.com.ingressos.inventory.domain.SeatRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reservar assentos: o caminho quente do pico. O comprador chega aqui direto, com o token da fila;
 * o principal não participa.
 */
@Service
public class ReservationService {

    private final AdmissionTokenVerifier tokens;
    private final SeatReservations reservations;
    private final Clock clock;
    private final Duration holdDuration;

    public ReservationService(AdmissionTokenVerifier tokens, SeatReservations reservations, Clock clock,
            @Value("${inventory.hold.duration}") Duration holdDuration) {
        this.tokens = tokens;
        this.reservations = reservations;
        this.clock = clock;
        this.holdDuration = holdDuration;
    }

    /**
     * Uma transação por pedido. Se nenhum assento for obtido, a exceção desfaz a reserva gravada
     * pela estratégia, e nada fica no banco.
     */
    @Transactional
    public Hold reserve(String admissionToken, SeatRequest request) {
        BuyerId buyer = tokens.verify(admissionToken);
        HoldId holdId = HoldId.random();
        Instant expiresAt = clock.instant().plus(holdDuration);

        SeatReservations.Outcome outcome = reservations.reserve(holdId, buyer, request, expiresAt);
        if (outcome.obtained().isEmpty()) {
            throw new NoSeatAvailableException("Nenhum dos assentos pedidos está livre");
        }
        return new Hold(holdId, buyer, request, outcome.obtained(), outcome.lockedPrice(), expiresAt,
                HoldStatus.ACTIVE);
    }
}
