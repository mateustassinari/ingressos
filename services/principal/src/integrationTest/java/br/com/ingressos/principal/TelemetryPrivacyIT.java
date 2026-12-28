package br.com.ingressos.principal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Nenhum dado da pessoa sai do serviço nos rastros, nas métricas e nos registros (ADR 15). O destino aqui é um servidor
 * falso, que guarda tudo o que chega; o protocolo é binário, mas os textos vão nele sem codificação.
 */
@PrincipalIntegrationTest
class TelemetryPrivacyIT {

    private static final String NAME = "Marivalda Segredo";
    private static final String EMAIL = "marivalda.segredo@exemplo.com";
    private static final String PASSWORD = "SenhaSecreta!2027";
    private static final String CPF = "52998224725";
    private static final List<String> PERSONAL =
            List.of(NAME, "Marivalda", EMAIL, "marivalda", PASSWORD, CPF, "529.982.247-25", "eyJ");

    private static final Map<String, StringBuffer> RECEIVED = new ConcurrentHashMap<>();
    private static final HttpServer DESTINATION = startDestination();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ObservationRegistry observations;

    @DynamicPropertySource
    static void sendToTheFakeDestination(DynamicPropertyRegistry registry) {
        registry.add("OTLP_ENDPOINT", () -> "http://127.0.0.1:" + DESTINATION.getAddress().getPort());
        registry.add("TELEMETRY_ENABLED", () -> "true");
        registry.add("management.tracing.export.enabled", () -> "true");
        registry.add("management.logging.export.enabled", () -> "true");
        registry.add("management.otlp.metrics.export.enabled", () -> "true");
        registry.add("management.otlp.metrics.export.step", () -> "PT1S");
    }

    @AfterAll
    static void stopDestination() {
        DESTINATION.stop(0);
    }

    @Test
    void nothingAboutThePersonLeavesTheService() {
        register();
        // De novo: o e-mail e o CPF já têm conta.
        register();
        login(PASSWORD);
        login("Errada!2027abc");
        // O banco recusa a linha e cita todos os valores dela, inclusive o nome.
        jdbc.sql("DELETE FROM identity.account").update();
        jdbc.sql("ALTER TABLE identity.account ADD COLUMN broken integer NOT NULL").update();
        try {
            assertThat(register()).isEqualTo(409);
        } finally {
            jdbc.sql("ALTER TABLE identity.account DROP COLUMN broken").update();
        }
        // O descuido que o filtro cobre: alguém escreveu o dado no registro ou na mensagem de um erro.
        LoggerFactory.getLogger("descuido").warn("conta de {} com o CPF {} fim-do-teste", EMAIL, CPF,
                new IllegalStateException("conta de " + NAME));
        // O mesmo num rastro: o erro de uma etapa vai com ela.
        assertThatIllegalStateException().isThrownBy(() -> Observation.createNotStarted("etapa-que-falha", observations)
                .highCardinalityKeyValue("conta", EMAIL)
                .observe(() -> {
                    throw new IllegalStateException("conta de " + NAME);
                }));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(received("/v1/logs")).as("registros; chegou algo em %s", RECEIVED.keySet())
                    .contains("Detail: ***", "IllegalStateException", "fim-do-teste");
            assertThat(received("/v1/traces"))
                    .contains("POST /accounts/login", "etapa-que-falha", "IllegalStateException");
            assertThat(received("/v1/metrics")).contains("http.server.request.duration");
        });
        assertThat(PERSONAL).allSatisfy(value -> RECEIVED.forEach(
                (path, text) -> assertThat(text.toString()).as(path).doesNotContain(value)));
    }

    private int register() {
        return mvc.post().uri("/accounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "%s", "email": "%s", "password": "%s", "cpf": "%s"}
                """.formatted(NAME, EMAIL, PASSWORD, CPF)).exchange().getResponse().getStatus();
    }

    private void login(String password) {
        mvc.post().uri("/accounts/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"email": "%s", "password": "%s"}
                """.formatted(EMAIL, password)).exchange();
    }

    private static String received(String path) {
        return RECEIVED.getOrDefault(path, new StringBuffer()).toString();
    }

    private static HttpServer startDestination() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                RECEIVED.computeIfAbsent(exchange.getRequestURI().getPath(), path -> new StringBuffer()).append(body);
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            // Cada envio numa thread: um que demore não segura os outros.
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
