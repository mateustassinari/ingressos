package br.com.ingressos.principal.catalog.adapter.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

/** Corpos das requisições de evento e sessão. A validação aqui é de formato; as regras ficam no domínio. */
final class EventRequests {

    private EventRequests() {
    }

    record CreateEvent(@NotNull UUID organizationId, @NotBlank String name) {
    }

    record RenameEvent(@NotBlank String name) {
    }

    record RejectEvent(@NotBlank String reason) {
    }

    record CreateEventDay(@NotNull Instant startsAt) {
    }

    record PublishEventDay(@NotNull Instant waitingRoomOpensAt, @NotNull Instant salesOpenAt) {
    }
}
