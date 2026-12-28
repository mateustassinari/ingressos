package br.com.ingressos.principal.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;

class WarmUpTest {

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private int status = 400;
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " " + body);
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsInvalidRegistrationsToItself() throws Exception {
        warmUp(server.getAddress().getPort());

        assertThat(requests).hasSize(3).allSatisfy(request -> assertThat(request)
                .startsWith("POST /accounts ")
                .contains("\"email\": \"sem arroba\""));
    }

    @Test
    void stopsWhenTheRegistrationIsNotRefused() throws Exception {
        status = 201;

        warmUp(server.getAddress().getPort());

        assertThat(requests).hasSize(1);
    }

    @Test
    void serviceStartsEvenWhenWarmUpFails() {
        int port = server.getAddress().getPort();
        server.stop(0);

        assertThatCode(() -> warmUp(port)).doesNotThrowAnyException();
    }

    @Test
    void doesNothingWithoutAServer() {
        assertThatCode(() -> new WarmUp(new MockEnvironment()).run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();
        assertThat(requests).isEmpty();
    }

    private static void warmUp(int port) throws Exception {
        new WarmUp(new MockEnvironment().withProperty("local.server.port", String.valueOf(port)))
                .run(new DefaultApplicationArguments());
    }
}
