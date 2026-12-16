package br.com.ingressos.demo.application;

import java.util.UUID;

public class SceneNotFoundException extends RuntimeException {

    public SceneNotFoundException(UUID eventDayId) {
        super("Nenhuma cena com a sessão " + eventDayId);
    }
}
