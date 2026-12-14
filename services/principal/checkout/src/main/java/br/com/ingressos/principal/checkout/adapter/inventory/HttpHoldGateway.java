package br.com.ingressos.principal.checkout.adapter.inventory;

import br.com.ingressos.principal.checkout.application.HoldGateway;
import br.com.ingressos.principal.checkout.application.HoldGatewayUnavailableException;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.shared.Money;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Chama as rotas {@code /internal/holds} do Inventário. As respostas esperadas viram resultados; só o
 * que é passageiro (rede, timeout, erro 5xx) vira {@link HoldGatewayUnavailableException}.
 *
 * <ul>
 *   <li>404: a reserva não existe ou é de outro comprador;
 *   <li>409: a reserva está em outro estado, informado em {@code holdStatus} (por exemplo, venceu).
 * </ul>
 */
public class HttpHoldGateway implements HoldGateway {

    private final RestClient inventory;

    public HttpHoldGateway(RestClient inventory) {
        this.inventory = inventory;
    }

    @Override
    public StartResult startConfirmation(UUID holdId, BuyerId buyer) {
        try {
            @Nullable HoldResponse hold = call(() -> inventory.post().uri("/internal/holds/{id}/confirmation-start", holdId)
                    .body(Map.of("buyerId", buyer.value()))
                    .retrieve()
                    .body(HoldResponse.class));
            if (hold == null) {
                throw new HoldGatewayUnavailableException("Inventário respondeu sem corpo");
            }
            return new Started(Money.of(hold.total()));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return new Unavailable("NOT_FOUND");
            }
            if (e.getStatusCode().isSameCodeAs(HttpStatus.CONFLICT)) {
                return new Unavailable(holdStatus(e));
            }
            throw unexpected(e);
        }
    }

    @Override
    public boolean confirm(UUID holdId) {
        try {
            call(() -> inventory.post().uri("/internal/holds/{id}/confirmation", holdId).retrieve().toBodilessEntity());
            return true;
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.CONFLICT)) {
                return false;
            }
            throw unexpected(e);
        }
    }

    @Override
    public void releaseForFailedPayment(UUID holdId) {
        try {
            call(() -> inventory.post().uri("/internal/holds/{id}/payment-failure", holdId).retrieve()
                    .toBodilessEntity());
        } catch (HttpClientErrorException e) {
            // 409: a reserva já foi confirmada. Não acontece numa recusa de pagamento; fica registrado.
            throw unexpected(e);
        }
    }

    /**
     * Executa a chamada; erro de cliente (4xx) sobe para quem chamou interpretar, e o resto (rede,
     * timeout, 5xx) é passageiro.
     */
    private static <T> @Nullable T call(Call<T> call) {
        try {
            return call.run();
        } catch (HttpClientErrorException e) {
            throw e;
        } catch (RestClientException e) {
            throw new HoldGatewayUnavailableException("Inventário indisponível: " + e.getMessage(), e);
        }
    }

    private static String holdStatus(HttpClientErrorException e) {
        ProblemBody problem = e.getResponseBodyAs(ProblemBody.class);
        String status = problem == null ? null : problem.holdStatus();
        return status == null ? "UNKNOWN" : status;
    }

    private static HoldGatewayUnavailableException unexpected(HttpClientErrorException e) {
        HttpStatusCode code = e.getStatusCode();
        return new HoldGatewayUnavailableException("Resposta inesperada do Inventário: " + code.value(), e);
    }

    @FunctionalInterface
    private interface Call<T> {
        @Nullable T run();
    }

    /** Só o que o Checkout usa da resposta do Inventário. O total vem em reais, como texto ("600.00"). */
    record HoldResponse(String total, String status) {
    }

    record ProblemBody(@Nullable String holdStatus) {
    }
}
