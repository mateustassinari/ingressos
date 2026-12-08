package br.com.ingressos.shared;

import java.util.UUID;

/** Organização produtora. Compartilhado porque quase todo contexto isola os dados por organização. */
public record OrganizationId(UUID value) {

    public static OrganizationId random() {
        return new OrganizationId(UUID.randomUUID());
    }
}
