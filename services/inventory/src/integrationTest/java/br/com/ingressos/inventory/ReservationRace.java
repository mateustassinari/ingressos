package br.com.ingressos.inventory;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.NoSeatAvailableException;
import br.com.ingressos.inventory.application.ReservationService;
import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.BuyerId;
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
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Uma corrida: centenas de compradores, cada um numa virtual thread, esperam a mesma largada e pedem
 * dois assentos vizinhos numa fileira pequena. Depois conta os assentos em mais de uma reserva ativa.
 * A estratégia é a que a aplicação do teste estiver usando.
 */
final class ReservationRace {

    static final int BUYERS = 300;
    static final int SEATS = 20;

    private ReservationRace() {
    }

    static Round run(StockService stock, ReservationService reservations, JdbcClient jdbc) throws Exception {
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
                        reservations.reserve(new Admission(BuyerId.random(), eventDay),
                                new IdempotencyKey(UUID.randomUUID().toString()), request);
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

    static String report(String strategy, List<Round> rounds) {
        StringBuilder report = new StringBuilder("\n").append(strategy).append(": ")
                .append(BUYERS).append(" compradores disputando ").append(SEATS).append(" assentos, ")
                .append(rounds.size()).append(" rodadas\n");
        for (int i = 0; i < rounds.size(); i++) {
            Round r = rounds.get(i);
            report.append("  rodada ").append(i + 1).append(": ")
                    .append(r.duplicatedSeats()).append(" assentos em mais de uma reserva, ")
                    .append(r.extraSales()).append(" vendas a mais, ")
                    .append(r.distinctSeats()).append(" assentos vendidos\n");
        }
        return report.toString();
    }

    /**
     * @param duplicatedSeats assentos em mais de uma reserva ativa
     * @param extraSales vendas além de uma por assento
     */
    record Round(long duplicatedSeats, long extraSales, long holdSeats, long distinctSeats) {
    }
}
