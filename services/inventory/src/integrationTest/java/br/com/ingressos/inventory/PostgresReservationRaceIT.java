package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A mesma corrida da estratégia ingênua, agora com a estratégia Postgres: nenhum assento pode
 * aparecer em duas reservas, em nenhuma rodada.
 */
@InventoryIntegrationTest
class PostgresReservationRaceIT {

    private static final int ROUNDS = 5;

    @Autowired
    private StockService stock;

    @Autowired
    private ReservationService reservations;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void neverSellsTheSameSeatTwice() throws Exception {
        List<ReservationRace.Round> rounds = new ArrayList<>();
        for (int i = 0; i < ROUNDS; i++) {
            rounds.add(ReservationRace.run(stock, reservations, jdbc));
        }
        System.out.println(ReservationRace.report("Estratégia Postgres", rounds));

        assertThat(rounds).allSatisfy(round -> {
            assertThat(round.duplicatedSeats()).isZero();
            assertThat(round.extraSales()).isZero();
            assertThat(round.distinctSeats()).isLessThanOrEqualTo(ReservationRace.SEATS);
        });
        // A disputa foi real: com 300 compradores para 20 assentos, quase todos os assentos saem.
        assertThat(rounds).allSatisfy(round -> assertThat(round.distinctSeats()).isGreaterThanOrEqualTo(15));
    }
}
