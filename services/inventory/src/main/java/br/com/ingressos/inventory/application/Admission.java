package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;

/** O que o token da fila garante: esta conta foi chamada para comprar nesta sessão. */
public record Admission(BuyerId buyer, EventDayId eventDayId) {
}
