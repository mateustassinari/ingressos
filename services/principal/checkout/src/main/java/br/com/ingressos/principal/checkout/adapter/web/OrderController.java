package br.com.ingressos.principal.checkout.adapter.web;

import br.com.ingressos.principal.checkout.application.CheckoutService;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.Order;
import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.shared.Money;
import br.com.ingressos.telemetry.TraceTags;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.security.Principal;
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
 * Pedidos. O comprador é a conta logada: o id vem do token de login, já conferido (ADR 8), e nunca do
 * corpo nem de outro cabeçalho.
 */
@RestController
class OrderController {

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
    ResponseEntity<OrderResponse> place(Principal login,
            @RequestHeader(IDEMPOTENCY_HEADER) @Pattern(regexp = "[A-Za-z0-9_.:-]{1,100}") String idempotencyKey,
            @Valid @RequestBody PlaceOrderRequest body) {
        var placement = checkout.place(buyer(login), body.holdId(), idempotencyKey);
        Order order = placement.order();
        TraceTags.order(order.id().value());
        TraceTags.hold(order.holdId());
        var response = ResponseEntity.created(URI.create("/orders/" + order.id().value()));
        if (placement.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(OrderResponse.from(order));
    }

    @GetMapping("/orders/{id}")
    OrderResponse find(Principal login, @PathVariable UUID id) {
        return OrderResponse.from(checkout.find(new OrderId(id), buyer(login)));
    }

    private static BuyerId buyer(Principal login) {
        return new BuyerId(UUID.fromString(login.getName()));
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
