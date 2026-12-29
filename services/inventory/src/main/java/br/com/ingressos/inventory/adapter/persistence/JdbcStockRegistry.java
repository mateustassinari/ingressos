package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.PublishedEventDay;
import br.com.ingressos.inventory.application.StockRegistry;
import br.com.ingressos.inventory.domain.EventDayId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Grava o estoque da sessão: setores, lotes e as vagas, todas livres. No numerado, um registro por assento; na pista,
 * um número por setor. */
@Repository
class JdbcStockRegistry implements StockRegistry {

    private final JdbcClient jdbc;

    JdbcStockRegistry(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean exists(EventDayId eventDayId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM section WHERE event_day_id = :id)")
                .param("id", eventDayId.value())
                .query(Boolean.class)
                .single();
    }

    @Override
    public void register(PublishedEventDay eventDay) {
        UUID id = eventDay.eventDayId().value();
        for (PublishedEventDay.Section section : eventDay.sections()) {
            jdbc.sql("""
                    INSERT INTO section (event_day_id, name, mode, capacity, available)
                    VALUES (:id, :name, :mode, :capacity, CASE :mode WHEN 'GENERAL_ADMISSION' THEN :capacity END)
                    """)
                    .param("id", id)
                    .param("name", section.name())
                    .param("mode", section.mode())
                    .param("capacity", section.capacity())
                    .update();

            for (int position = 0; position < section.tiers().size(); position++) {
                PublishedEventDay.Tier tier = section.tiers().get(position);
                jdbc.sql("""
                        INSERT INTO price_tier (event_day_id, section, position, name, price_cents, max_quantity,
                                                available_until)
                        VALUES (:id, :section, :position, :name, :price, :maxQuantity, :until)
                        """)
                        .param("id", id)
                        .param("section", section.name())
                        .param("position", position)
                        .param("name", tier.name())
                        .param("price", tier.priceCents())
                        .param("maxQuantity", tier.maxQuantity())
                        .param("until", timestamp(tier.availableUntil()))
                        .update();
            }

            for (PublishedEventDay.Row row : section.rows()) {
                for (int number = 1; number <= row.seats(); number++) {
                    jdbc.sql("""
                            INSERT INTO seat (id, event_day_id, section, row_label, number, status)
                            VALUES (:seat, :id, :section, :row, :number, 'FREE')
                            """)
                            .param("seat", UUID.randomUUID())
                            .param("id", id)
                            .param("section", section.name())
                            .param("row", row.label())
                            .param("number", number)
                            .update();
                }
            }
        }
    }

    private static @Nullable Timestamp timestamp(@Nullable Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
