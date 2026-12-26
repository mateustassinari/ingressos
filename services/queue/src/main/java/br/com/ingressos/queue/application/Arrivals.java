package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.QueueDomainEvent.QueuePositionAssigned;
import br.com.ingressos.queue.domain.QueuePosition;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A parte da entrada que acontece numa transação só: o lugar, o token usado e o evento (ADR 6). */
@Service
class Arrivals {

    private final QueuePositions positions;
    private final QueueEventPublisher events;
    private final VerificationSettings settings;

    Arrivals(QueuePositions positions, QueueEventPublisher events, VerificationSettings settings) {
        this.positions = positions;
        this.events = events;
        this.settings = settings;
    }

    /**
     * O que aconteceu com o pedido.
     *
     * @param created false se a conta já tinha o lugar
     * @param verificationStarted se o token deste pedido precisa ser conferido agora
     */
    record Arrival(QueuePosition position, boolean created, boolean verificationStarted) {
    }

    /**
     * Dá um lugar a quem chega, inclusive a quem já teve a vez e deixou o tempo acabar. Quem já tem um recebe o
     * mesmo de volta; se falta a verificação dele, o token deste pedido vale como a nova tentativa.
     *
     * @throws VerificationTokenReusedException se o token já serviu para outra entrada; nada é gravado
     */
    @Transactional
    public Arrival register(EventDayId eventDayId, AccountId accountId, String token, Instant now) {
        positions.closeTimeOver(eventDayId, accountId, now);
        Optional<QueuePosition> created = positions.append(eventDayId, accountId, now);
        if (created.isPresent()) {
            QueuePosition position = created.get();
            useToken(token, now);
            events.publish(new QueuePositionAssigned(eventDayId, position.id(), position.number(), now));
            return new Arrival(position, true, true);
        }
        QueuePosition existing = positions.findLatest(eventDayId, accountId).orElseThrow();
        if (existing.needsVerification(now, settings.abandonedAfter())
                && positions.startVerification(existing.id(), now, now.minus(settings.abandonedAfter()))) {
            useToken(token, now);
            return new Arrival(positions.findLatest(eventDayId, accountId).orElseThrow(), false, true);
        }
        return new Arrival(existing, false, false);
    }

    private void useToken(String token, Instant now) {
        if (!positions.useToken(sha256(token), now.plus(settings.tokenValidity()))) {
            throw new VerificationTokenReusedException();
        }
    }

    private static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Todo Java traz o SHA-256", e);
        }
    }
}
