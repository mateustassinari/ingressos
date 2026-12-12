package br.com.ingressos.inventory.adapter.persistence;

import br.com.ingressos.inventory.application.IdempotencyKey;
import br.com.ingressos.inventory.application.IdempotencyKeys;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Chaves de idempotência no Postgres.
 *
 * <p><b>Duas tentativas ao mesmo tempo:</b> o {@code INSERT ... ON CONFLICT DO NOTHING} da segunda
 * espera a primeira transação terminar, porque a chave primária ainda não está decidida. Se a primeira
 * gravou, a segunda não insere e lê o registro dela; se a primeira desfez tudo (nenhum assento livre),
 * a segunda insere e tenta reservar.
 */
@Repository
class JdbcIdempotencyKeys implements IdempotencyKeys {

    private final JdbcClient jdbc;

    JdbcIdempotencyKeys(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Claim> claim(BuyerId buyer, IdempotencyKey key, String fingerprint, Instant now) {
        int inserted = jdbc.sql("""
                INSERT INTO idempotency_key (buyer_id, key_value, fingerprint, created_at)
                VALUES (:buyer, :key, :fingerprint, :now)
                ON CONFLICT (buyer_id, key_value) DO NOTHING
                """)
                .param("buyer", buyer.value())
                .param("key", key.value())
                .param("fingerprint", fingerprint)
                .param("now", Timestamp.from(now))
                .update();
        if (inserted == 1) {
            return Optional.empty();
        }
        return Optional.of(jdbc.sql("""
                SELECT fingerprint, hold_id FROM idempotency_key WHERE buyer_id = :buyer AND key_value = :key
                """)
                .param("buyer", buyer.value())
                .param("key", key.value())
                .query((rs, n) -> new Claim(rs.getString("fingerprint"), holdId(rs.getObject("hold_id", UUID.class))))
                .single());
    }

    @Override
    public void attach(BuyerId buyer, IdempotencyKey key, HoldId holdId) {
        jdbc.sql("UPDATE idempotency_key SET hold_id = :hold WHERE buyer_id = :buyer AND key_value = :key")
                .param("hold", holdId.value())
                .param("buyer", buyer.value())
                .param("key", key.value())
                .update();
    }

    private static @Nullable HoldId holdId(@Nullable UUID value) {
        return value == null ? null : new HoldId(value);
    }
}
