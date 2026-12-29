package br.com.ingressos.queue.adapter.persistence;

import br.com.ingressos.queue.application.CallingLine;
import br.com.ingressos.queue.domain.DropReason;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import br.com.ingressos.queue.domain.QueuePosition;
import br.com.ingressos.telemetry.CommittedMetrics;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * A chamada em SQL. {@code SKIP LOCKED} faz duas instâncias da Fila trabalharem sem esperar uma pela outra e sem
 * chamar a mesma pessoa.
 */
@Repository
class JdbcCallingLine implements CallingLine {

    private final JdbcClient jdbc;
    private final CommittedMetrics.Count soldOut;

    JdbcCallingLine(JdbcClient jdbc, CommittedMetrics metrics) {
        this.jdbc = jdbc;
        this.soldOut = metrics.count("ingressos.queue.drops", "reason", DropReason.SOLD_OUT.name());
    }

    @Override
    public List<EventDayId> withPeopleToCall(Instant now) {
        return jdbc.sql("""
                SELECT r.event_day_id FROM waiting_room r
                WHERE r.sales_open_at <= :now
                  AND NOT EXISTS (SELECT 1 FROM availability a
                                  WHERE a.event_day_id = r.event_day_id AND a.available = 0)
                  AND EXISTS (SELECT 1 FROM queue_position p
                              WHERE p.event_day_id = r.event_day_id AND p.status = 'WAITING')
                """)
                .param("now", Timestamp.from(now))
                .query((row, index) -> new EventDayId(row.getObject("event_day_id", UUID.class)))
                .list();
    }

    @Override
    public Optional<Spent> lock(EventDayId eventDayId) {
        return jdbc.sql("SELECT last_call_at FROM waiting_room WHERE event_day_id = :id FOR UPDATE SKIP LOCKED")
                .param("id", eventDayId.value())
                .query((row, index) -> new Spent(PositionRows.instant(row.getTimestamp("last_call_at"))))
                .optional();
    }

    @Override
    public void spend(EventDayId eventDayId, Instant until) {
        jdbc.sql("UPDATE waiting_room SET last_call_at = :until WHERE event_day_id = :id")
                .param("id", eventDayId.value())
                .param("until", Timestamp.from(until))
                .update();
    }

    /**
     * Só as verificadas: a pendente mantém o lugar e é a próxima assim que for verificada. O {@code MATERIALIZED}
     * garante que a lista é montada uma vez só; sem ele, o banco poderia refazê-la e chamar gente a mais.
     */
    @Override
    public List<QueuePosition> callNext(EventDayId eventDayId, int people, Instant confirmBy) {
        return jdbc.sql("""
                WITH next_in_line AS MATERIALIZED (
                    SELECT id AS next_id FROM queue_position
                    WHERE event_day_id = :eventDay AND status = 'WAITING'
                    ORDER BY coalesce(moved_to, number), number
                    LIMIT :people
                    FOR UPDATE SKIP LOCKED)
                UPDATE queue_position SET status = 'CALLED', confirm_by = :confirmBy
                FROM next_in_line WHERE id = next_id
                RETURNING\s""" + PositionRows.COLUMNS)
                .param("eventDay", eventDayId.value())
                .param("people", people)
                .param("confirmBy", Timestamp.from(confirmBy))
                .query(PositionRows::map)
                .list();
    }

    @Override
    public int countCalled(EventDayId eventDayId) {
        return jdbc.sql("SELECT count(*) FROM queue_position WHERE event_day_id = :eventDay AND status = 'CALLED'")
                .param("eventDay", eventDayId.value())
                .query(Integer.class)
                .single();
    }

    @Override
    public long countInLine(EventDayId eventDayId, long atMost) {
        return jdbc.sql("""
                SELECT count(*) FROM (SELECT 1 FROM queue_position
                                      WHERE event_day_id = :eventDay AND status IN ('PENDING', 'WAITING')
                                      LIMIT :atMost) in_line
                """)
                .param("eventDay", eventDayId.value())
                .param("atMost", atMost)
                .query(Long.class)
                .single();
    }

    /** Primeiro acha onde a fila é cortada; depois libera do corte para trás, sem travar quem fica. */
    @Override
    public int dropSoldOutAfter(EventDayId eventDayId, long kept, int limit) {
        int dropped = jdbc.sql("""
                WITH cut AS MATERIALIZED (
                    SELECT coalesce(moved_to, number) AS place, number FROM queue_position
                    WHERE event_day_id = :eventDay AND status IN ('PENDING', 'WAITING')
                    ORDER BY coalesce(moved_to, number), number
                    OFFSET :kept LIMIT 1),
                without_chance AS MATERIALIZED (
                    SELECT p.id AS drop_id FROM queue_position p, cut
                    WHERE p.event_day_id = :eventDay AND p.status IN ('PENDING', 'WAITING')
                      AND (coalesce(p.moved_to, p.number), p.number) >= (cut.place, cut.number)
                    LIMIT :limit
                    FOR UPDATE OF p SKIP LOCKED)
                UPDATE queue_position SET status = 'DROPPED', drop_reason = 'SOLD_OUT', verifying_since = NULL
                FROM without_chance WHERE id = drop_id
                """)
                .param("eventDay", eventDayId.value())
                .param("kept", kept)
                .param("limit", limit)
                .update();
        if (dropped > 0) {
            soldOut.add(dropped);
        }
        return dropped;
    }

    @Override
    public List<QueuePosition> lockExpiredCalls(Instant now, int limit) {
        return jdbc.sql("SELECT " + PositionRows.COLUMNS + """
                 FROM queue_position
                WHERE status = 'CALLED' AND confirm_by < :now
                ORDER BY confirm_by, number
                LIMIT :limit
                FOR UPDATE SKIP LOCKED
                """)
                .param("now", Timestamp.from(now))
                .param("limit", limit)
                .query(PositionRows::map)
                .list();
    }

    @Override
    public int renewCalls(Instant confirmBy) {
        return jdbc.sql("UPDATE queue_position SET confirm_by = :confirmBy WHERE status = 'CALLED'")
                .param("confirmBy", Timestamp.from(confirmBy))
                .update();
    }

    @Override
    public long placeAfter(EventDayId eventDayId, int people) {
        return jdbc.sql("""
                SELECT coalesce(max(place), 0) + 1 FROM (
                    SELECT coalesce(moved_to, number) AS place FROM queue_position
                    WHERE event_day_id = :eventDay AND status IN ('PENDING', 'WAITING')
                    ORDER BY coalesce(moved_to, number), number
                    LIMIT :people) next_in_line
                """)
                .param("eventDay", eventDayId.value())
                .param("people", people)
                .query(Long.class)
                .single();
    }

    @Override
    public void requeue(PositionId id, long place) {
        jdbc.sql("""
                UPDATE queue_position SET status = 'WAITING', moved_to = :place, last_chance = true, confirm_by = NULL
                WHERE id = :id
                """)
                .param("id", id.value())
                .param("place", place)
                .update();
    }

    @Override
    public void drop(PositionId id) {
        jdbc.sql("""
                UPDATE queue_position SET status = 'DROPPED', drop_reason = 'ABSENT', confirm_by = NULL
                WHERE id = :id
                """)
                .param("id", id.value())
                .update();
    }

    @Override
    public boolean admit(PositionId id, Instant now, Instant until) {
        return jdbc.sql("""
                UPDATE queue_position SET status = 'ADMITTED', confirm_by = NULL, admitted_until = :until
                WHERE id = :id AND status = 'CALLED' AND confirm_by >= :now
                """)
                .param("id", id.value())
                .param("now", Timestamp.from(now))
                .param("until", Timestamp.from(until))
                .update() == 1;
    }
}
