package br.com.ingressos.queue.application;

import br.com.ingressos.queue.domain.PositionId;
import br.com.ingressos.queue.domain.PositionStatus;
import java.time.Instant;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Confere o token com o fornecedor depois de a pessoa já ter recebido o lugar: a demora dele não segura a
 * resposta nem muda a ordem (ADR 7).
 */
public class HumanVerifier {

    private static final Logger LOG = LoggerFactory.getLogger(HumanVerifier.class);

    private final HumanVerification verification;
    private final QueuePositions positions;
    private final Executor executor;
    /** Na abertura da sala chega muita gente junta: o teto protege o fornecedor e o banco. */
    private final Semaphore turns;

    public HumanVerifier(HumanVerification verification, QueuePositions positions, Executor executor,
            int maxConcurrent) {
        this.verification = verification;
        this.positions = positions;
        this.executor = executor;
        this.turns = new Semaphore(maxConcurrent, true);
    }

    void verifyLater(PositionId position, Instant startedAt, String token) {
        executor.execute(() -> verify(position, startedAt, token));
    }

    private void verify(PositionId position, Instant startedAt, String token) {
        turns.acquireUninterruptibly();
        try {
            boolean human = verification.isHuman(token);
            positions.finishVerification(position, startedAt, human ? PositionStatus.WAITING : PositionStatus.DROPPED);
        } catch (HumanVerificationUnavailableException e) {
            LOG.warn("Verificação humana indisponível; a posição {} continua pendente: {}", position.value(),
                    e.getMessage());
            positions.cancelVerification(position, startedAt);
        } catch (RuntimeException e) {
            // Fica como abandonada: depois do prazo, a página manda outro token.
            LOG.error("Falha ao verificar a posição {}", position.value(), e);
        } finally {
            turns.release();
        }
    }
}
