package br.com.ingressos.queue.adapter.persistence;

import br.com.ingressos.queue.application.Availabilities;
import br.com.ingressos.queue.domain.Availability;
import br.com.ingressos.queue.domain.EventDayId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAvailabilities implements Availabilities {

    private final JdbcClient jdbc;

    JdbcAvailabilities(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(EventDayId eventDayId, long revision, Availability availability) {
        jdbc.sql("""
                INSERT INTO availability AS known (event_day_id, revision, available, may_return)
                VALUES (:eventDay, :revision, :available, :mayReturn)
                ON CONFLICT (event_day_id) DO UPDATE
                SET revision = excluded.revision, available = excluded.available, may_return = excluded.may_return
                WHERE known.revision < excluded.revision
                """)
                .param("eventDay", eventDayId.value())
                .param("revision", revision)
                .param("available", availability.available())
                .param("mayReturn", availability.mayReturn())
                .update();
    }

    @Override
    public Optional<Availability> find(EventDayId eventDayId) {
        return jdbc.sql("SELECT available, may_return FROM availability WHERE event_day_id = :eventDay")
                .param("eventDay", eventDayId.value())
                .query((row, index) -> new Availability(row.getInt("available"), row.getInt("may_return")))
                .optional();
    }

    @Override
    public List<EventDayId> withoutTicketsAndPeopleWaiting() {
        return jdbc.sql("""
                SELECT a.event_day_id FROM availability a
                WHERE a.available = 0
                  AND EXISTS (SELECT 1 FROM queue_position p
                              WHERE p.event_day_id = a.event_day_id AND p.status IN ('PENDING', 'WAITING'))
                """)
                .query((row, index) -> new EventDayId(row.getObject("event_day_id", UUID.class)))
                .list();
    }
}
