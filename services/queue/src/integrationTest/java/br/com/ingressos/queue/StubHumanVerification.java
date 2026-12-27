package br.com.ingressos.queue;

import br.com.ingressos.queue.application.HumanVerification;
import br.com.ingressos.queue.application.HumanVerificationUnavailableException;
import br.com.ingressos.queue.application.VerificationTokenExpiredException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Fornecedor da verificação para os testes. O começo do token diz a resposta: robot, down, expired ou slow. */
public final class StubHumanVerification implements HumanVerification {

    private final Map<String, CountDownLatch> slow = new ConcurrentHashMap<>();

    @Override
    public boolean isHuman(String token) {
        if (token.startsWith("down")) {
            throw new HumanVerificationUnavailableException("fora do ar", null);
        }
        if (token.startsWith("expired")) {
            throw new VerificationTokenExpiredException();
        }
        if (token.startsWith("slow")) {
            try {
                if (!latch(token).await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("O teste não liberou " + token);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        return !token.contains("robot");
    }

    /** Deixa responder a verificação de um token {@code slow}. */
    public void answer(String token) {
        latch(token).countDown();
    }

    private CountDownLatch latch(String token) {
        return slow.computeIfAbsent(token, t -> new CountDownLatch(1));
    }
}
