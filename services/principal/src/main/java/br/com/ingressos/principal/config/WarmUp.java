package br.com.ingressos.principal.config;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Faz alguns pedidos ao próprio serviço assim que ele liga. O Java só carrega cada classe no primeiro uso: sem isso, a
 * primeira leva de compradores espera por elas. O cadastro vai com um e-mail inválido de propósito: passa pela
 * segurança, pela leitura do JSON, pela validação e pelo limite no Redis, e é recusado antes de chegar ao banco.
 */
@Component
@ConditionalOnBooleanProperty("warm-up.enabled")
class WarmUp implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WarmUp.class);
    private static final int REQUESTS = 3;
    private static final String INVALID_REGISTRATION = """
            {"name": "Aquecimento", "email": "sem arroba", "password": "", "cpf": ""}""";

    private final Environment environment;

    WarmUp(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) throws InterruptedException {
        // A porta em que o servidor abriu de fato. Nos testes sem servidor, ela não existe.
        Integer port = environment.getProperty("local.server.port", Integer.class);
        if (port == null) {
            return;
        }
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/accounts"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(INVALID_REGISTRATION))
                .build();
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build()) {
            for (int i = 0; i < REQUESTS; i++) {
                int status = client.send(request, BodyHandlers.discarding()).statusCode();
                // Recusado pelo e-mail ou, depois de religar muitas vezes seguidas, pelo limite de cadastros.
                if (status < 400 || status >= 500) {
                    log.warn("Aquecimento interrompido: o cadastro inválido respondeu {}", status);
                    return;
                }
            }
            log.info("Aquecido com {} pedidos", REQUESTS);
        } catch (IOException e) {
            // Só os primeiros pedidos ficam mais lentos: não é motivo para o serviço não ligar.
            log.warn("Não deu para aquecer o serviço", e);
        }
    }
}
