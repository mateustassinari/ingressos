package br.com.ingressos.queue.adapter.persistence;

import br.com.ingressos.queue.application.WaitingRooms;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.WaitingRoom;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWaitingRooms implements WaitingRooms {

    private final JdbcClient jdbc;

    JdbcWaitingRooms(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void addIfAbsent(WaitingRoom room) {
        jdbc.sql("""
                INSERT INTO waiting_room (event_day_id, opens_at, sales_open_at)
                VALUES (:id, :opensAt, :salesOpenAt)
                ON CONFLICT (event_day_id) DO NOTHING
                """)
                .param("id", room.eventDayId().value())
                .param("opensAt", Timestamp.from(room.opensAt()))
                .param("salesOpenAt", Timestamp.from(room.salesOpenAt()))
                .update();
    }

    @Override
    public Optional<WaitingRoom> find(EventDayId eventDayId) {
        return jdbc.sql("SELECT opens_at, sales_open_at FROM waiting_room WHERE event_day_id = :id")
                .param("id", eventDayId.value())
                .query((row, index) -> new WaitingRoom(eventDayId, row.getTimestamp("opens_at").toInstant(),
                        row.getTimestamp("sales_open_at").toInstant()))
                .optional();
    }
}
