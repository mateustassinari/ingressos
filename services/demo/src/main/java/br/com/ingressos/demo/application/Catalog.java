package br.com.ingressos.demo.application;

import java.util.UUID;

/** Porta: o catálogo do principal, onde a cena cria e publica a sessão. */
public interface Catalog {

    /** Cria o evento, aprova, cria a sessão com o setor e publica. Devolve o id da sessão. */
    UUID publish(SessionSpec spec);
}
