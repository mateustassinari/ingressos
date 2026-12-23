package br.com.ingressos.queue;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** A Fila subiu com a Identidade fora do ar: sem chave nenhuma, pede para tentar de novo, e não para logar. */
@QueueIntegrationTest
@TestPropertySource(properties = "test.context=identity-never-reached")
class IdentityNeverReachedIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StubIdentity identity;

    @Test
    void loginCannotBeCheckedUntilTheKeysArrive() {
        String login = identity.login(UUID.randomUUID());
        identity.setAvailable(false);

        assertThat(mvc.get().uri("/event-days/" + UUID.randomUUID() + "/queue-position").header("Authorization", login)
                .exchange()).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }
}
