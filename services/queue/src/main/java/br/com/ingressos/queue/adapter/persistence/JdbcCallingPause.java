package br.com.ingressos.queue.adapter.persistence;

import br.com.ingressos.queue.application.CallingPause;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCallingPause implements CallingPause {

    private static final String STATE = "SELECT paused, resumed_at FROM calling_pause WHERE id = 1";

    private final JdbcClient jdbc;

    JdbcCallingPause(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public State current() {
        return read(STATE);
    }

    /** {@code FOR SHARE}: várias salas chamam ao mesmo tempo, mas a pausa espera por elas. */
    @Override
    public State hold() {
        return read(STATE + " FOR SHARE");
    }

    @Override
    public boolean pause() {
        return jdbc.sql("UPDATE calling_pause SET paused = true WHERE id = 1 AND NOT paused").update() == 1;
    }

    @Override
    public boolean resume(Instant now) {
        return jdbc.sql("UPDATE calling_pause SET paused = false, resumed_at = :now WHERE id = 1 AND paused")
                .param("now", Timestamp.from(now))
                .update() == 1;
    }

    private State read(String sql) {
        return jdbc.sql(sql)
                .query((row, index) -> new State(row.getBoolean("paused"),
                        PositionRows.instant(row.getTimestamp("resumed_at"))))
                .single();
    }
}
