package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.AvailabilityNotices;
import br.com.ingressos.inventory.domain.AvailabilityChanged;
import br.com.ingressos.inventory.domain.EventDayId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAvailabilityNotices implements AvailabilityNotices {

    private final JdbcClient jdbc;

    JdbcAvailabilityNotices(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<EventDayId> eventDays() {
        return jdbc.sql("SELECT DISTINCT event_day_id FROM section")
                .query((rs, n) -> new EventDayId(rs.getObject("event_day_id", UUID.class))).list();
    }

    /**
     * A linha do aviso é travada antes da contagem: com duas instâncias, a segunda espera e conta depois da primeira, e
     * um aviso de número maior nunca leva um retrato mais velho. A contagem não trava nenhuma vaga.
     */
    @Override
    public Optional<AvailabilityChanged> refresh(EventDayId eventDayId) {
        jdbc.sql("""
                INSERT INTO availability_notice (event_day_id, revision, available, may_return)
                VALUES (:eventDay, 0, -1, -1) ON CONFLICT (event_day_id) DO NOTHING
                """).param("eventDay", eventDayId.value()).update();
        jdbc.sql("SELECT 1 FROM availability_notice WHERE event_day_id = :eventDay FOR UPDATE")
                .param("eventDay", eventDayId.value()).query(Integer.class).single();
        return jdbc.sql("""
                WITH seats AS (SELECT count(*) FILTER (WHERE status = 'FREE') AS free,
                                      count(*) FILTER (WHERE status = 'HELD') AS held
                               FROM seat WHERE event_day_id = :eventDay),
                     standing AS (SELECT coalesce(sum(available), 0) AS free
                                  FROM section WHERE event_day_id = :eventDay),
                     standing_held AS (SELECT coalesce(sum(hs.quantity), 0) AS held
                                       FROM hold h JOIN hold_standing hs ON hs.hold_id = h.id
                                       WHERE h.event_day_id = :eventDay
                                         AND h.status IN ('ACTIVE', 'AWAITING_CONFIRMATION')),
                     now_free AS (SELECT seats.free + standing.free AS available,
                                         seats.held + standing_held.held AS may_return
                                  FROM seats, standing, standing_held)
                UPDATE availability_notice n
                SET revision = n.revision + 1, available = f.available, may_return = f.may_return
                FROM now_free f
                WHERE n.event_day_id = :eventDay AND (n.available, n.may_return) <> (f.available, f.may_return)
                RETURNING n.revision, n.available, n.may_return
                """)
                .param("eventDay", eventDayId.value())
                .query((rs, n) -> new AvailabilityChanged(eventDayId, rs.getLong("revision"), rs.getInt("available"),
                        rs.getInt("may_return")))
                .optional();
    }
}
