package br.com.ingressos.principal.payment.adapter.persistence;

import br.com.ingressos.principal.payment.application.PspHealth;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPspHealth implements PspHealth {

    private final JdbcClient jdbc;

    JdbcPspHealth(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean isAvailable() {
        return jdbc.sql("SELECT available FROM payment.psp_health WHERE id = 1").query(Boolean.class).single();
    }

    @Override
    public boolean change(boolean available, Instant now) {
        return jdbc.sql("""
                UPDATE payment.psp_health SET available = :available, changed_at = :now
                WHERE id = 1 AND available <> :available
                """)
                .param("available", available)
                .param("now", Timestamp.from(now))
                .update() == 1;
    }
}
