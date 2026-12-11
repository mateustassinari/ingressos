package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.NoSeatAvailableException;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.inventory.domain.SeatRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Mede quantas vezes a estratégia ingênua vende o mesmo assento quando muita gente clica junto.
 *
 * <p>Centenas de compradores, cada um numa virtual thread, esperam a mesma largada e pedem dois
 * assentos vizinhos numa fileira pequena. No fim, conta os assentos que estão em mais de uma reserva
 * ativa. O teste não falha por causa disso: ele documenta o problema e imprime o número. A garantia
 * de zero duplicados fica no teste da estratégia correta.
 */
@InventoryIntegrationTest
class NaiveReservationRaceIT {

    private static final int ROUNDS = 5;
    private static final int BUYERS = 300;
    private static final int SEATS = 20;

    @Autowired
    private StockService stock;

    @Autowired
    private ReservationService reservations;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void measuresSeatsSoldMoreThanOnce() throws Exception {
        List<Round> rounds = new ArrayList<>();
        for (int i = 0; i < ROUNDS; i++) {
            rounds.add(race());
        }

        StringBuilder report = new StringBuilder("\nEstratégia ingênua: ")
                .append(BUYERS).append(" compradores disputando ").append(SEATS).append(" assentos, ")
                .append(ROUNDS).append(" rodadas\n");
        for (int i = 0; i < rounds.size(); i++) {
            Round r = rounds.get(i);
            report.append("  rodada ").append(i + 1).append(": ")
                    .append(r.duplicatedSeats()).append(" assentos em mais de uma reserva, ")
                    .append(r.extraSales()).append(" vendas a mais\n");
        }
        System.out.println(report);

        // Coerência da medição: cada reserva gravada aparece na contagem.
        rounds.forEach(r -> assertThat(r.holdSeats()).isGreaterThanOrEqualTo(r.distinctSeats()));
    }

    private Round race() throws Exception {
        EventDayId eventDay = EventDayId.random();
        stock.register(StockFixtures.oneRow(eventDay, SEATS));

        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> buyers = new ArrayList<>();
            for (int b = 0; b < BUYERS; b++) {
                buyers.add(executor.submit(() -> {
                    int first = 1 + ThreadLocalRandom.current().nextInt(SEATS - 1);
                    var request = new SeatRequest(eventDay, "Cadeira",
                            List.of(new SeatLabel("A", first), new SeatLabel("A", first + 1)));
                    start.await();
                    try {
                        reservations.reserve(UUID.randomUUID().toString(), request);
                    } catch (NoSeatAvailableException e) {
                        // Ninguém livre para este comprador: esperado quando a disputa é justa.
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> buyer : buyers) {
                buyer.get();
            }
        }

        long duplicated = jdbc.sql("""
                SELECT count(*) FROM (
                    SELECT hs.seat_id FROM hold_seat hs JOIN hold h ON h.id = hs.hold_id
                    WHERE h.event_day_id = :eventDay AND h.status = 'ACTIVE'
                    GROUP BY hs.seat_id HAVING count(*) > 1) d
                """).param("eventDay", eventDay.value()).query(Long.class).single();
        long holdSeats = jdbc.sql("""
                SELECT count(*) FROM hold_seat hs JOIN hold h ON h.id = hs.hold_id WHERE h.event_day_id = :eventDay
                """).param("eventDay", eventDay.value()).query(Long.class).single();
        long distinct = jdbc.sql("""
                SELECT count(DISTINCT hs.seat_id) FROM hold_seat hs JOIN hold h ON h.id = hs.hold_id
                WHERE h.event_day_id = :eventDay
                """).param("eventDay", eventDay.value()).query(Long.class).single();
        return new Round(duplicated, holdSeats - distinct, holdSeats, distinct);
    }

    private record Round(long duplicatedSeats, long extraSales, long holdSeats, long distinctSeats) {
    }
}
