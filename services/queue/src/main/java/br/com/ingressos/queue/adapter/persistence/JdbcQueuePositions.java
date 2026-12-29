package br.com.ingressos.queue.adapter.persistence;

import br.com.ingressos.queue.application.QueuePositions;
import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.DropReason;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import br.com.ingressos.queue.domain.PositionStatus;
import br.com.ingressos.queue.domain.QueuePosition;
import br.com.ingressos.telemetry.CommittedMetrics;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcQueuePositions implements QueuePositions {

    private final JdbcClient jdbc;
    private final CommittedMetrics.Count refused;
    private final CommittedMetrics.Count timeOver;

    JdbcQueuePositions(JdbcClient jdbc, CommittedMetrics metrics) {
        this.jdbc = jdbc;
        // Estas duas saídas da fila não têm evento: ninguém fora da Fila precisa saber delas.
        this.refused = metrics.count("ingressos.queue.drops", "reason", DropReason.NOT_HUMAN.name());
        this.timeOver = metrics.count("ingressos.queue.drops", "reason", DropReason.TIME_OVER.name());
    }

    /** O índice único decide: de dois pedidos simultâneos da mesma conta, só um ganha o lugar. */
    @Override
    public Optional<QueuePosition> append(EventDayId eventDayId, AccountId accountId, Instant now) {
        return jdbc.sql("""
                INSERT INTO queue_position (id, event_day_id, account_id, status, verifying_since, arrived_at)
                VALUES (:id, :eventDay, :account, 'PENDING', :now, :now)
                ON CONFLICT (event_day_id, account_id) WHERE status <> 'DROPPED' DO NOTHING
                RETURNING\s""" + PositionRows.COLUMNS)
                .param("id", PositionId.random().value())
                .param("eventDay", eventDayId.value())
                .param("account", accountId.value())
                .param("now", Timestamp.from(now))
                .query(PositionRows::map)
                .optional();
    }

    @Override
    public void closeTimeOver(EventDayId eventDayId, AccountId accountId, Instant now) {
        int closed = jdbc.sql("""
                UPDATE queue_position SET status = 'DROPPED', drop_reason = :reason
                WHERE event_day_id = :eventDay AND account_id = :account
                  AND status = 'ADMITTED' AND admitted_until <= :now
                """)
                .param("eventDay", eventDayId.value())
                .param("account", accountId.value())
                .param("reason", DropReason.TIME_OVER.name())
                .param("now", Timestamp.from(now))
                .update();
        if (closed > 0) {
            timeOver.add(closed);
        }
    }

    @Override
    public Optional<QueuePosition> findLatest(EventDayId eventDayId, AccountId accountId) {
        return jdbc.sql("SELECT " + PositionRows.COLUMNS + """
                 FROM queue_position
                WHERE event_day_id = :eventDay AND account_id = :account
                ORDER BY number DESC
                LIMIT 1
                """)
                .param("eventDay", eventDayId.value())
                .param("account", accountId.value())
                .query(PositionRows::map)
                .optional();
    }

    @Override
    public long countAhead(QueuePosition position) {
        return jdbc.sql("""
                SELECT count(*) FROM queue_position
                WHERE event_day_id = :eventDay AND status IN ('PENDING', 'WAITING')
                  AND (coalesce(moved_to, number), number) < (:place, :number)
                """)
                .param("eventDay", position.eventDayId().value())
                .param("place", position.place())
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
    public void finishVerification(PositionId id, Instant startedAt, boolean human) {
        int finished = jdbc.sql("""
                UPDATE queue_position SET status = :status, drop_reason = :dropReason, verifying_since = NULL
                WHERE id = :id AND status = 'PENDING' AND verifying_since = :startedAt
                """)
                .param("id", id.value())
                .param("status", (human ? PositionStatus.WAITING : PositionStatus.DROPPED).name())
                .param("dropReason", human ? null : DropReason.NOT_HUMAN.name())
                .param("startedAt", Timestamp.from(startedAt))
                .update();
        if (!human && finished == 1) {
            refused.add();
        }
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
}
