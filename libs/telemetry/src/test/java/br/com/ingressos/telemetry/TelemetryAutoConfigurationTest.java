package br.com.ingressos.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.observation.Observation;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TelemetryAutoConfigurationTest {

    private final TelemetryAutoConfiguration.WebConfiguration config = new TelemetryAutoConfiguration.WebConfiguration();

    @Test
    void healthChecksAreLeftOut() {
        assertThat(observes(request("/actuator/health/readiness"))).isFalse();
    }

    @Test
    void requestsAreObserved() {
        assertThat(observes(request("/accounts"))).isTrue();
    }

    @Test
    void everythingElseIsObserved() {
        assertThat(observes(new Observation.Context())).isTrue();
    }

    private boolean observes(Observation.Context context) {
        return config.withoutHealthChecks().test("http.server.requests", context);
    }

    private static Observation.Context request(String path) {
        return new ServerRequestObservationContext(new MockHttpServletRequest("GET", path),
                new MockHttpServletResponse());
    }
}
