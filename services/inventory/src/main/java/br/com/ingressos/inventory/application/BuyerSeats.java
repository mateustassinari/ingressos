package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;

/** Porta: quantos assentos uma conta já tem numa sessão. */
public interface BuyerSeats {

    /**
     * Conta os reservados e os comprados, e segura as outras reservas desta conta nesta sessão até o fim da transação.
     * Sem isso, dois pedidos ao mesmo tempo veriam o mesmo número, e os dois passariam.
     */
    int countForUpdate(BuyerId buyer, EventDayId eventDayId);
}
