package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Porta: as chaves de idempotência já usadas, por comprador. */
public interface IdempotencyKeys {

    /**
     * Registra a chave para este pedido, dentro da transação da reserva.
     *
     * <p>Se outra transação estiver registrando a mesma chave, espera ela terminar: assim, duas
     * tentativas simultâneas nunca reservam duas vezes.
     *
     * @return vazio se a chave é nova e ficou com este pedido; senão, o registro que já existia
     */
    Optional<Claim> claim(BuyerId buyer, IdempotencyKey key, String fingerprint, Instant now);

    /** Liga a chave à reserva criada, na mesma transação do {@link #claim}. */
    void attach(BuyerId buyer, IdempotencyKey key, HoldId holdId);

    /** Uma chave já usada: o pedido que ela representa e a reserva que gerou. */
    record Claim(String fingerprint, @Nullable HoldId holdId) {
    }
}
