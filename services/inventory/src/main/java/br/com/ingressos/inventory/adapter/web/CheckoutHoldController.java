package br.com.ingressos.inventory.adapter.web;

import br.com.ingressos.inventory.application.HoldConfirmationService;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.HoldId;
import br.com.ingressos.telemetry.TraceTags;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Os passos da saga do pagamento que o Checkout chama (ADR 3). Ficam sob {@code /internal}: são
 * chamadas entre serviços, não do comprador. Todas podem ser repetidas com o mesmo resultado.
 *
 * <p>Provisório: ainda sem autenticação entre serviços; o acesso a {@code /internal} será restrito
 * quando o ambiente sair da máquina local.
 */
@RestController
class CheckoutHoldController {

    private final HoldConfirmationService confirmations;

    CheckoutHoldController(HoldConfirmationService confirmations) {
        this.confirmations = confirmations;
    }

    /**
     * O comprador pediu para pagar: a reserva passa a vencer no prazo longo. A resposta traz o total
     * que o Checkout vai cobrar.
     */
    @PostMapping("/internal/holds/{holdId}/confirmation-start")
    HoldController.HoldResponse startConfirmation(@PathVariable UUID holdId,
            @Valid @RequestBody StartConfirmationRequest body) {
        TraceTags.hold(holdId);
        return HoldController.HoldResponse.from(
                confirmations.startConfirmation(new HoldId(holdId), new BuyerId(body.buyerId())));
    }

    /** Pagamento aprovado: os assentos viram venda. */
    @PostMapping("/internal/holds/{holdId}/confirmation")
    HoldController.HoldResponse confirm(@PathVariable UUID holdId) {
        TraceTags.hold(holdId);
        return HoldController.HoldResponse.from(confirmations.confirm(new HoldId(holdId)));
    }

    /** Pagamento recusado: a reserva é liberada e os assentos voltam ao estoque. */
    @PostMapping("/internal/holds/{holdId}/payment-failure")
    HoldController.HoldResponse releaseForFailedPayment(@PathVariable UUID holdId) {
        TraceTags.hold(holdId);
        return HoldController.HoldResponse.from(confirmations.releaseForFailedPayment(new HoldId(holdId)));
    }

    /** O comprador vem do Checkout, que confere quem está pagando; o Inventário confere se a reserva é dele. */
    record StartConfirmationRequest(@NotNull UUID buyerId) {
    }
}
