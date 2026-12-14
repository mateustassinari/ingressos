package br.com.ingressos.fakepsp.domain;

import java.time.Duration;

/**
 * Como o PSP falso se comporta nas próximas cobranças.
 *
 * @param decision o que ele decide: aprovar ou recusar
 * @param immediate true decide já na resposta; false responde PENDING e decide depois, por webhook
 * @param webhookDelay quanto o webhook demora para sair
 * @param sendWebhook false simula o webhook perdido: só a consulta descobre o resultado
 */
public record Behavior(ChargeStatus decision, boolean immediate, Duration webhookDelay, boolean sendWebhook) {

    public Behavior {
        if (decision == ChargeStatus.PENDING) {
            throw new IllegalArgumentException("A decisão é APPROVED ou DECLINED");
        }
        if (webhookDelay.isNegative()) {
            throw new IllegalArgumentException("Atraso do webhook não pode ser negativo");
        }
    }

    /** O padrão, como um PSP de verdade: responde PENDING e aprova pelo webhook dois segundos depois. */
    public static Behavior realistic() {
        return new Behavior(ChargeStatus.APPROVED, false, Duration.ofSeconds(2), true);
    }
}
