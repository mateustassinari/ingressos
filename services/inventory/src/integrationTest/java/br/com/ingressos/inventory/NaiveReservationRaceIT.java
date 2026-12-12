package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/**
 * Mede quantas vezes a estratégia ingênua vende o mesmo assento quando muita gente clica junto.
 * O teste não falha por causa disso: ele documenta o problema e imprime o número. A garantia de zero
 * duplicados fica no {@link PostgresReservationRaceIT}.
 */
@InventoryIntegrationTest
@TestPropertySource(properties = "inventory.reservation.strategy=naive")
class NaiveReservationRaceIT {

    private static final int ROUNDS = 5;

    @Autowired
    private StockService stock;

    @Autowired
    private ReservationService reservations;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void measuresSeatsSoldMoreThanOnce() throws Exception {
        List<ReservationRace.Round> rounds = new ArrayList<>();
        for (int i = 0; i < ROUNDS; i++) {
            rounds.add(ReservationRace.run(stock, reservations, jdbc));
        }
        System.out.println(ReservationRace.report("Estratégia ingênua", rounds));

        // Coerência da medição: cada reserva gravada aparece na contagem.
        rounds.forEach(r -> assertThat(r.holdSeats()).isGreaterThanOrEqualTo(r.distinctSeats()));
    }
}
