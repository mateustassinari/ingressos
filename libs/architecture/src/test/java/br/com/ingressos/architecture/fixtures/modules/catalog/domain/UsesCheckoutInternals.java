package br.com.ingressos.architecture.fixtures.modules.catalog.domain;

import br.com.ingressos.architecture.fixtures.modules.checkout.domain.Order;

/** Viola: usa o interior do checkout. */
public class UsesCheckoutInternals {

    public Order order() {
        return new Order();
    }
}
