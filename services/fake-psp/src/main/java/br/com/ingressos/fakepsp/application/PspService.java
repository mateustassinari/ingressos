package br.com.ingressos.fakepsp.application;

import br.com.ingressos.fakepsp.domain.Behavior;
import br.com.ingressos.fakepsp.domain.Charge;
import br.com.ingressos.fakepsp.domain.ChargeStatus;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

/**
 * Cobranças e estornos em memória. Como num PSP de verdade, a mesma Idempotency-Key devolve a mesma
 * cobrança: o cliente pode repetir a chamada quando a resposta não chega, sem cobrar duas vezes.
 */
@Service
public class PspService {

    private final Map<String, Charge> charges = new ConcurrentHashMap<>();
    private final Map<String, String> chargeByKey = new ConcurrentHashMap<>();
    private final Map<String, String> refundByKey = new ConcurrentHashMap<>();
    private final WebhookNotifier webhooks;
    private final ScheduledExecutorService scheduler;
    private final Clock clock;
    private volatile Behavior behavior = Behavior.realistic();

    public PspService(WebhookNotifier webhooks, ScheduledExecutorService scheduler, Clock clock) {
        this.webhooks = webhooks;
        this.scheduler = scheduler;
        this.clock = clock;
    }

    public void behave(Behavior next) {
        this.behavior = next;
    }

    public Behavior behavior() {
        return behavior;
    }

    public Charge charge(String idempotencyKey, String reference, long amountCents) {
        String id = chargeByKey.computeIfAbsent(idempotencyKey, key -> create(reference, amountCents).id());
        return find(id);
    }

    public Charge find(String id) {
        Charge charge = charges.get(id);
        if (charge == null) {
            throw new ChargeNotFoundException("Cobrança não encontrada: " + id);
        }
        return charge;
    }

    /** Estorna uma cobrança aprovada. A mesma chave devolve o mesmo estorno. */
    public String refund(String idempotencyKey, String chargeId) {
        find(chargeId);
        return refundByKey.computeIfAbsent(idempotencyKey, key -> "re_" + UUID.randomUUID());
    }

    private Charge create(String reference, long amountCents) {
        Behavior now = behavior;
        var pending = new Charge("ch_" + UUID.randomUUID(), reference, amountCents, ChargeStatus.PENDING,
                clock.instant());
        Charge decided = pending.decide(now.decision());
        if (now.immediate()) {
            charges.put(decided.id(), decided);
            return decided;
        }
        // Responde PENDING. A decisão já está tomada, mas só aparece depois do atraso.
        charges.put(pending.id(), pending);
        if (now.sendWebhook()) {
            var _ = scheduler.schedule(() -> {
                charges.put(decided.id(), decided);
                webhooks.send(decided);
            }, now.webhookDelay().toMillis(), TimeUnit.MILLISECONDS);
        } else {
            // Webhook perdido: a decisão vale na consulta, mas o aviso nunca sai.
            var _ = scheduler.schedule(() -> charges.put(decided.id(), decided), now.webhookDelay().toMillis(),
                    TimeUnit.MILLISECONDS);
        }
        return pending;
    }
}
