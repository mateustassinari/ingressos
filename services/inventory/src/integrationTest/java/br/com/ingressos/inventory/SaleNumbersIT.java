package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** Os números da tela são os do banco: uma reserva desfeita no último passo não é contada (ADR 15). */
@InventoryIntegrationTest
class SaleNumbersIT {

    @Autowired
    private ReservationService reservations;

    @Autowired
    private StockService stock;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private MeterRegistry registry;

    private final EventDayId eventDay = EventDayId.random();

    @BeforeEach
    void openSale() {
        stock.register(StockFixtures.oneRow(eventDay, 10));
    }

    @Test
    void reservationUndoneAtTheLastStepIsNotCounted() {
        double holds = holds();
        double seats = seats();

        transactions.executeWithoutResult(status -> {
            reserve("A", 1, 2);
            status.setRollbackOnly();
        });
        assertThat(holds()).isEqualTo(holds);
        assertThat(seats()).isEqualTo(seats);

        reserve("A", 1, 2);
        assertThat(holds()).isEqualTo(holds + 1);
        assertThat(seats()).isEqualTo(seats + 2);
    }

    /** O app repetiu o pedido porque a resposta demorou: continua sendo uma reserva só. */
    @Test
    void repeatedRequestIsCountedOnce() {
        double holds = holds();
        var admission = new Admission(new BuyerId(UUID.randomUUID()), eventDay);
        var key = new IdempotencyKey(UUID.randomUUID().toString());
        var request = new SeatRequest(eventDay, "Cadeira", List.of(new SeatLabel("A", 5)));

        reservations.reserve(admission, key, request);
        reservations.reserve(admission, key, request);

        assertThat(holds()).isEqualTo(holds + 1);
    }

    private void reserve(String row, int first, int second) {
        reservations.reserve(new Admission(new BuyerId(UUID.randomUUID()), eventDay),
                new IdempotencyKey(UUID.randomUUID().toString()), new SeatRequest(eventDay, "Cadeira",
                        List.of(new SeatLabel(row, first), new SeatLabel(row, second))));
    }

    private double holds() {
        return registry.get("ingressos.holds").tag("outcome", "CREATED").counter().count();
    }

    private double seats() {
        return registry.get("ingressos.seats.reserved").counter().count();
    }
}
