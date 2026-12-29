package br.com.ingressos.inventory.domain;

/** O que o comprador pediu num setor: assentos escolhidos ou uma quantidade de vagas de pista. */
public sealed interface TicketRequest permits SeatRequest, StandingRequest {

    EventDayId eventDayId();

    String section();

    /** Quantos ingressos foram pedidos. */
    int quantity();
}
