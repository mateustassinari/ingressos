package br.com.ingressos.queue.domain;

import java.util.UUID;

/** Sessão do evento (uma data e horário). Cada uma tem a sua sala de espera. */
public record EventDayId(UUID value) {
}
