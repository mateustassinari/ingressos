package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.SeatMap;
import br.com.ingressos.inventory.application.SeatMaps;
import br.com.ingressos.inventory.domain.EventDayId;
import br.com.ingressos.inventory.domain.PriceLadder;
import br.com.ingressos.inventory.domain.SeatLabel;
import br.com.ingressos.shared.Money;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lê o mapa de assentos sem travar nada: é um retrato para acompanhar a venda, e a reserva não espera
 * por ele. As três consultas rodam em {@code REPEATABLE READ}: todas veem o banco no mesmo instante, e
 * o lote vigente bate com os assentos retidos.
 */
@Repository
class JdbcSeatMaps implements SeatMaps {

    private final JdbcClient jdbc;
    private final Clock clock;

    JdbcSeatMaps(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<SeatMap> find(EventDayId eventDayId) {
        List<SectionRow> sections = jdbc.sql("""
                SELECT name, mode, capacity, current_tier, taken_in_tier, available FROM section
                WHERE event_day_id = :eventDay ORDER BY name
                """)
                .param("eventDay", eventDayId.value())
                .query((rs, n) -> new SectionRow(rs.getString("name"), rs.getString("mode"), rs.getInt("capacity"),
                        rs.getInt("current_tier"), rs.getInt("taken_in_tier"), rs.getInt("available")))
                .list();
        if (sections.isEmpty()) {
            return Optional.empty();
        }

        Map<String, List<SeatMap.Tier>> tiers = jdbc.sql("""
                SELECT section, name, price_cents, max_quantity, available_until FROM price_tier
                WHERE event_day_id = :eventDay ORDER BY section, position
                """)
                .param("eventDay", eventDayId.value())
                .query((rs, n) -> Map.entry(rs.getString("section"), new SeatMap.Tier(rs.getString("name"),
                        Money.ofCents(rs.getLong("price_cents")), rs.getObject("max_quantity", Integer.class),
                        JdbcHolds.instant(rs.getTimestamp("available_until")))))
                .list().stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())));

        // Reservas que ainda valem contam como "ativas"; as que venceram ou foram liberadas, como "encerradas".
        Map<String, List<SeatMap.Seat>> seats = jdbc.sql("""
                SELECT s.section, s.row_label, s.number, s.status,
                       count(h.id) FILTER (WHERE h.status IN ('ACTIVE', 'AWAITING_CONFIRMATION', 'CONFIRMED'))
                           AS active_holds,
                       count(h.id) FILTER (WHERE h.status IN ('EXPIRED', 'RELEASED')) AS ended_holds
                FROM seat s
                LEFT JOIN hold_seat hs ON hs.seat_id = s.id
                LEFT JOIN hold h ON h.id = hs.hold_id
                WHERE s.event_day_id = :eventDay
                GROUP BY s.id
                """)
                .param("eventDay", eventDayId.value())
                .query((rs, n) -> {
                    String status = rs.getString("status");
                    return Map.entry(rs.getString("section"), new SeatMap.Seat(
                            new SeatLabel(rs.getString("row_label"), rs.getInt("number")), status,
                            rs.getInt("active_holds"), "FREE".equals(status) && rs.getInt("ended_holds") > 0));
                })
                .list().stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())));

        Instant now = clock.instant();
        var result = new ArrayList<SeatMap.Section>();
        for (SectionRow section : sections) {
            List<SeatMap.Seat> sectionSeats = new ArrayList<>(seats.getOrDefault(section.name(), List.of()));
            sectionSeats.sort(Comparator.comparing(SeatMap.Seat::label));
            List<SeatMap.Tier> ladder = tiers.getOrDefault(section.name(), List.of());
            // A linha do setor só muda quando alguém reserva: se a data do lote chegou depois, o vigente já é outro.
            PriceLadder.Position position = PriceLadder.current(ladder.stream().map(tier -> PriceLadder.Tier.at(now,
                    tier.name(), tier.price(), tier.maxQuantity(), tier.availableUntil())).toList(),
                    new PriceLadder.Position(section.currentTier(), section.takenInTier()));
            result.add(new SeatMap.Section(section.name(), section.mode(), section.capacity(), position.current(),
                    position.takenInCurrent(), sectionSeats.isEmpty() ? section.available()
                            : (int) sectionSeats.stream().filter(seat -> "FREE".equals(seat.status())).count(),
                    ladder, sectionSeats));
        }
        return Optional.of(new SeatMap(eventDayId, result));
    }

    private record SectionRow(String name, String mode, int capacity, int currentTier, int takenInTier, int available) {
    }
}
