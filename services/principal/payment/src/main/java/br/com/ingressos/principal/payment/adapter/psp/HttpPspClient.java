package br.com.ingressos.principal.payment.adapter.psp;

import br.com.ingressos.principal.payment.application.PspClient;
import br.com.ingressos.principal.payment.application.PspUnavailableException;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * A camada anticorrupção do PSP: chama a API dele e traduz as respostas. O status em texto do PSP
 * vira {@link PspPaymentStatus}; um status que não conhecemos é tratado como pendente, para a consulta
 * tentar de novo depois, em vez de decidir errado.
 */
public class HttpPspClient implements PspClient {

    private final RestClient psp;

    public HttpPspClient(RestClient psp) {
        this.psp = psp;
    }

    @Override
    public PspCharge charge(String idempotencyKey, UUID orderId, long amountCents) {
        return translate(call(() -> psp.post().uri("/charges")
                .header("Idempotency-Key", idempotencyKey)
                .body(Map.of("reference", orderId.toString(), "amountCents", amountCents))
                .retrieve()
                .body(ChargeResponse.class)));
    }

    @Override
    public PspCharge find(String paymentId) {
        return translate(call(() -> psp.get().uri("/charges/{id}", paymentId).retrieve().body(ChargeResponse.class)));
    }

    @Override
    public void refund(String idempotencyKey, String paymentId, long amountCents) {
        call(() -> psp.post().uri("/refunds")
                .header("Idempotency-Key", idempotencyKey)
                .body(Map.of("chargeId", paymentId, "amountCents", amountCents))
                .retrieve()
                .toBodilessEntity());
    }

    /** Se o PSP está no ar. Não cobra ninguém: é o teste feito enquanto o circuito está aberto. */
    public boolean ping() {
        try {
            psp.get().uri("/health").retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            return false;
        }
    }

    /** Tradução do status do PSP; o webhook usa a mesma, para os dois caminhos decidirem igual. */
    public static PspPaymentStatus status(String pspStatus) {
        return switch (pspStatus) {
            case "APPROVED" -> PspPaymentStatus.APPROVED;
            case "DECLINED" -> PspPaymentStatus.DECLINED;
            default -> PspPaymentStatus.PENDING;
        };
    }

    private static PspCharge translate(@Nullable ChargeResponse response) {
        if (response == null) {
            throw new PspUnavailableException("PSP respondeu sem corpo", null);
        }
        return new PspCharge(response.id(), status(response.status()));
    }

    private static <T> @Nullable T call(Call<T> call) {
        try {
            return call.run();
        } catch (RestClientException e) {
            throw new PspUnavailableException("PSP indisponível: " + e.getMessage(), e);
        }
    }

    @FunctionalInterface
    private interface Call<T> {
        @Nullable T run();
    }

    /** Só o que usamos da resposta do PSP. */
    record ChargeResponse(String id, String status) {
    }
}
