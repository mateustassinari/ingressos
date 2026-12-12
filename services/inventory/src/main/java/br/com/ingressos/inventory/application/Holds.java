package br.com.ingressos.inventory.application;

import br.com.ingressos.inventory.domain.Hold;
import br.com.ingressos.inventory.domain.HoldId;
import java.util.Optional;

/** Porta: leitura das reservas gravadas. */
public interface Holds {

    Optional<Hold> find(HoldId id);
}
