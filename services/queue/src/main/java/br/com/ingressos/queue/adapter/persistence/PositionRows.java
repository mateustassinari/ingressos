package br.com.ingressos.queue.adapter.persistence;

import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.DropReason;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import br.com.ingressos.queue.domain.PositionStatus;
import br.com.ingressos.queue.domain.QueuePosition;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Lê uma linha de {@code queue_position}. */
final class PositionRows {

    static final String COLUMNS = "id, event_day_id, account_id, number, moved_to, status, verifying_since, "
            + "arrived_at, last_chance, confirm_by, admitted_until, drop_reason";

    private PositionRows() {
    }

    static QueuePosition map(ResultSet row, int index) throws SQLException {
        String dropReason = row.getString("drop_reason");
        return new QueuePosition(new PositionId(row.getObject("id", UUID.class)),
                new EventDayId(row.getObject("event_day_id", UUID.class)),
                new AccountId(row.getObject("account_id", UUID.class)), row.getLong("number"),
                row.getObject("moved_to", Long.class), PositionStatus.valueOf(row.getString("status")),
                instant(row.getTimestamp("verifying_since")), row.getTimestamp("arrived_at").toInstant(),
                row.getBoolean("last_chance"), instant(row.getTimestamp("confirm_by")),
                instant(row.getTimestamp("admitted_until")),
                dropReason == null ? null : DropReason.valueOf(dropReason));
    }

    static @Nullable Instant instant(@Nullable Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
