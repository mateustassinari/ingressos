package br.com.ingressos.principal.checkout.adapter.web;

import br.com.ingressos.principal.checkout.application.CheckoutService;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.shared.Money;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pedidos. O comprador vem do cabeçalho {@code X-Buyer-Id}: provisório, até existir a Identidade; aí ele
 * passa a vir da sessão autenticada.
 */
@RestController
class OrderController {

    static final String BUYER_HEADER = "X-Buyer-Id";
    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final CheckoutService checkout;

    OrderController(CheckoutService checkout) {
        this.checkout = checkout;
    }

    /**
     * Paga uma reserva. A resposta já traz o andamento: {@code PAID} se o PSP aprovou na hora,
     * {@code AWAITING_PAYMENT} se ele ainda vai decidir, {@code NOT_PAID} se recusou ou a reserva venceu.
     */
    @PostMapping("/orders")
    ResponseEntity<OrderResponse> place(@RequestHeader(BUYER_HEADER) UUID buyer,
            @RequestHeader(IDEMPOTENCY_HEADER) @Pattern(regexp = "[A-Za-z0-9_.:-]{1,100}") String idempotencyKey,
            @Valid @RequestBody PlaceOrderRequest body) {
        var placement = checkout.place(new BuyerId(buyer), body.holdId(), idempotencyKey);
        Order order = placement.order();
        var response = ResponseEntity.created(URI.create("/orders/" + order.id().value()));
        if (placement.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(OrderResponse.from(order));
    }

    @GetMapping("/orders/{id}")
    OrderResponse find(@RequestHeader(BUYER_HEADER) UUID buyer, @PathVariable UUID id) {
        return OrderResponse.from(checkout.find(new OrderId(id), new BuyerId(buyer)));
    }

    record PlaceOrderRequest(@NotNull UUID holdId) {
    }

    /** O que o comprador vê: o status do pedido, nunca os passos internos da saga. */
    record OrderResponse(UUID orderId, UUID holdId, String status, @Nullable String amount, Instant createdAt) {

        static OrderResponse from(Order order) {
            Money amount = order.amount();
            return new OrderResponse(order.id().value(), order.holdId(), order.status().name(),
                    amount == null ? null : amount.toPlainString(), order.createdAt());
        }
    }
}
