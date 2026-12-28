package br.com.ingressos.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.mock.http.client.MockClientHttpRequest;

class NamedPeerConventionTest {

    private final NamedPeerConvention convention = new NamedPeerConvention("inventory");

    @Test
    void nameSaysWhoIsCalledAndKeepsTheIdsOut() {
        assertThat(name("http://localhost:8081/internal/holds/{id}/confirmation"))
                .isEqualTo("inventory POST /internal/holds/{id}/confirmation");
        assertThat(name("/internal/holds/{id}")).isEqualTo("inventory POST /internal/holds/{id}");
        assertThat(name("http://localhost:8081")).isEqualTo("inventory POST");
        assertThat(name(null)).isEqualTo("inventory POST");
    }

    @Test
    void metricsAlsoSayWhoIsCalled() {
        assertThat(convention.getLowCardinalityKeyValues(context(null)))
                .contains(KeyValue.of("peer.service", "inventory"));
    }

    private String name(@Nullable String template) {
        return convention.getContextualName(context(template));
    }

    private static ClientRequestObservationContext context(@Nullable String template) {
        var context = new ClientRequestObservationContext(
                new MockClientHttpRequest(HttpMethod.POST, URI.create("http://localhost:8081/x")));
        context.setUriTemplate(template);
        return context;
    }
}
