package br.com.ingressos.demo.adapter.http;

import br.com.ingressos.demo.application.Catalog;
import br.com.ingressos.demo.application.SceneFailedException;
import br.com.ingressos.demo.application.SessionSpec;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Publica a sessão da cena pela API do catálogo, os mesmos passos de um organizador: cria o evento,
 * envia para aprovação, aprova, cria a sessão e o setor e publica. As datas ficam no futuro, contadas
 * do relógio, para a sessão ser sempre válida.
 */
public class HttpCatalog implements Catalog {

    private final RestClient principal;
    private final Clock clock;

    public HttpCatalog(RestClient principal, Clock clock) {
        this.principal = principal;
        this.clock = clock;
    }

    @Override
    public UUID publish(SessionSpec spec) {
        try {
            Instant today = Instant.now(clock).truncatedTo(ChronoUnit.DAYS);
            UUID event = id(principal.post().uri("/events")
                    .body(Map.of("organizationId", UUID.randomUUID(), "name", spec.eventName()))
                    .retrieve().body(Created.class));
            principal.post().uri("/events/{id}/submission", event).retrieve().toBodilessEntity();
            principal.post().uri("/events/{id}/approval", event).retrieve().toBodilessEntity();
            UUID day = id(principal.post().uri("/events/{id}/days", event)
                    .body(Map.of("startsAt", today.plus(Duration.ofDays(90)).plus(Duration.ofHours(21))))
                    .retrieve().body(Created.class));
            principal.post().uri("/event-days/{id}/sections", day)
                    .body(Map.of("name", spec.section(), "mode", "RESERVED_SEATING",
                            "seatRows", spec.rows().stream()
                                    .map(row -> Map.of("label", row.label(), "seats", row.seats())).toList(),
                            "priceTiers", tiers(spec.tiers())))
                    .retrieve().toBodilessEntity();
            Instant salesOpen = today.plus(Duration.ofDays(30)).plus(Duration.ofHours(12));
            principal.post().uri("/event-days/{id}/publication", day)
                    .body(Map.of("waitingRoomOpensAt", salesOpen.minus(Duration.ofHours(1)), "salesOpenAt", salesOpen))
                    .retrieve().toBodilessEntity();
            return day;
        } catch (RestClientException e) {
            throw new SceneFailedException("O principal não publicou a sessão. Ele está rodando na porta configurada?", e);
        }
    }

    private static List<Map<String, Object>> tiers(List<SessionSpec.Tier> tiers) {
        return tiers.stream().map(tier -> {
            Map<String, Object> body = new HashMap<>();
            body.put("name", tier.name());
            body.put("price", tier.price());
            if (tier.maxQuantity() != null) {
                body.put("maxQuantity", tier.maxQuantity());
            }
            return body;
        }).toList();
    }

    private static UUID id(@Nullable Created created) {
        if (created == null) {
            throw new SceneFailedException("O principal respondeu sem o id criado");
        }
        return created.id();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Created(UUID id) {
    }
}
