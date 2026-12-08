package br.com.ingressos.architecture.fixtures.modules.catalog.domain;

import br.com.ingressos.architecture.fixtures.modules.checkout.api.OrderPaid;

/** Permitido: usa o checkout pelo pacote api. */
public class UsesCheckoutApi {

    public String describe(OrderPaid event) {
        return event.orderId();
    }
}
