package br.com.ingressos.architecture.fixtures.layers.application;

import br.com.ingressos.architecture.fixtures.layers.adapter.SeatRepositoryJdbc;

/** Viola: caso de uso usando o adaptador direto, sem porta. */
public class ReserveSeats {

    private final SeatRepositoryJdbc repository = new SeatRepositoryJdbc();

    public Object repository() {
        return repository;
    }
}
