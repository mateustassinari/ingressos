package br.com.ingressos.queue.adapter.persistence;

import br.com.ingressos.queue.application.QueuePositions;
import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import br.com.ingressos.queue.domain.PositionStatus;
import br.com.ingressos.queue.domain.QueuePosition;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcQueuePositions implements QueuePositions {

    private static final String COLUMNS =
            "id, event_day_id, account_id, number, status, verifying_since, arrived_at";

    private final JdbcClient jdbc;

    JdbcQueuePositions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** O índice único decide: de dois pedidos simultâneos da mesma conta, só um ganha o lugar. */
    @Override
    public Optional<QueuePosition> append(EventDayId eventDayId, AccountId accountId, Instant now) {
        return jdbc.sql("""
                INSERT INTO queue_position (id, event_day_id, account_id, status, verifying_since, arrived_at)
                VALUES (:id, :eventDay, :account, 'PENDING', :now, :now)
                ON CONFLICT (event_day_id, account_id) WHERE status <> 'DROPPED' DO NOTHING
                RETURNING\s""" + COLUMNS)
                .param("id", PositionId.random().value())
                .param("eventDay", eventDayId.value())
                .param("account", accountId.value())
                .param("now", Timestamp.from(now))
                .query(JdbcQueuePositions::position)
                .optional();
    }

    @Override
    public Optional<QueuePosition> findLatest(EventDayId eventDayId, AccountId accountId) {
        return jdbc.sql("SELECT " + COLUMNS + """
                 FROM queue_position
                WHERE event_day_id = :eventDay AND account_id = :account
                ORDER BY number DESC
                LIMIT 1
                """)
                .param("eventDay", eventDayId.value())
                .param("account", accountId.value())
                .query(JdbcQueuePositions::position)
                .optional();
    }

    @Override
    public long countAhead(QueuePosition position) {
        return jdbc.sql("""
                SELECT count(*) FROM queue_position
                WHERE event_day_id = :eventDay AND number < :number AND status <> 'DROPPED'
                """)
                .param("eventDay", position.eventDayId().value())
                .param("number", position.number())
                .query(Long.class)
                .single();
    }

    @Override
    public boolean startVerification(PositionId id, Instant now, Instant abandonedBefore) {
        return jdbc.sql("""
                UPDATE queue_position SET verifying_since = :now
                WHERE id = :id AND status = 'PENDING'
                  AND (verifying_since IS NULL OR verifying_since < :abandonedBefore)
                """)
                .param("id", id.value())
                .param("now", Timestamp.from(now))
                .param("abandonedBefore", Timestamp.from(abandonedBefore))
                .update() == 1;
    }

    @Override
    public void finishVerification(PositionId id, Instant startedAt, PositionStatus result) {
        jdbc.sql("""
                UPDATE queue_position SET status = :status, verifying_since = NULL
                WHERE id = :id AND status = 'PENDING' AND verifying_since = :startedAt
                """)
                .param("id", id.value())
                .param("status", result.name())
                .param("startedAt", Timestamp.from(startedAt))
                .update();
    }

    @Override
    public void cancelVerification(PositionId id, Instant startedAt) {
        jdbc.sql("""
                UPDATE queue_position SET verifying_since = NULL
                WHERE id = :id AND status = 'PENDING' AND verifying_since = :startedAt
                """)
                .param("id", id.value())
                .param("startedAt", Timestamp.from(startedAt))
                .update();
    }

    @Override
    public boolean useToken(byte[] tokenHash, Instant expiresAt) {
        return jdbc.sql("""
                INSERT INTO used_verification_token (token_hash, expires_at) VALUES (:hash, :expiresAt)
                ON CONFLICT (token_hash) DO NOTHING
                """)
                .param("hash", tokenHash)
                .param("expiresAt", Timestamp.from(expiresAt))
                .update() == 1;
    }

    @Override
    public int deleteTokensExpiredBefore(Instant now) {
        return jdbc.sql("DELETE FROM used_verification_token WHERE expires_at < :now")
                .param("now", Timestamp.from(now))
                .update();
    }

    private static QueuePosition position(ResultSet row, int index) throws SQLException {
        Timestamp verifyingSince = row.getTimestamp("verifying_since");
        return new QueuePosition(new PositionId(row.getObject("id", UUID.class)),
                new EventDayId(row.getObject("event_day_id", UUID.class)),
                new AccountId(row.getObject("account_id", UUID.class)), row.getLong("number"),
                PositionStatus.valueOf(row.getString("status")),
                verifyingSince == null ? null : verifyingSince.toInstant(),
                row.getTimestamp("arrived_at").toInstant());
    }
}
