package br.com.ingressos.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.transport.SenderContext;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class TracedHttpTest {

    private final AtomicReference<Headers> received = new AtomicReference<>();
    private final AtomicInteger observed = new AtomicInteger();
    private HttpServer server;
    private TracedHttp http;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            received.set(exchange.getRequestHeaders());
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        var observations = ObservationRegistry.create();
        observations.observationConfig().observationHandler(new WritesTraceHeaders());
        http = new TracedHttp(observations);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void ourServicesReceiveTheTrace() {
        call(http.toOurService("inventory"));

        assertThat(received.get()).containsKeys("Traceparent", "Tracestate", "Baggage");
    }

    @Test
    void outsidersDoNotReceiveTheTraceButTheCallIsObserved() {
        call(http.toOutsider("psp"));

        assertThat(received.get()).doesNotContainKeys("Traceparent", "Tracestate", "Baggage");
        assertThat(observed).hasValue(1);
    }

    private void call(RestClient.Builder client) {
        client.baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build()
                .get().uri("/").retrieve().toBodilessEntity();
    }

    /** O que o rastreador de verdade faz ao começar uma chamada: escreve o rastro nos cabeçalhos dela. */
    private final class WritesTraceHeaders implements ObservationHandler<SenderContext<Object>> {

        @Override
        public void onStart(SenderContext<Object> context) {
            observed.incrementAndGet();
            var carrier = context.getCarrier();
            if (carrier != null) {
                TracedHttp.TRACE_HEADERS.forEach(name -> context.getSetter().set(carrier, name, "x"));
            }
        }

        @Override
        public boolean supportsContext(Observation.Context context) {
            return context instanceof SenderContext<?>;
        }
    }
}
