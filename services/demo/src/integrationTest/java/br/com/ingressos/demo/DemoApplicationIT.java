package br.com.ingressos.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** A aplicação sobe sem os outros serviços, e a página e a API de cenas respondem. */
@SpringBootTest
@AutoConfigureMockMvc
class DemoApplicationIT {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void servesThePage() {
        assertThat(mvc.get().uri("/index.html")).hasStatusOk().bodyText().contains("Abrir a venda");
    }

    /** É daqui que o Inventário do perfil demo busca a chave dos compradores simulados. */
    @Test
    void publishesOnlyThePublicKey() {
        assertThat(mvc.get().uri("/.well-known/queue-keys.json")).hasStatusOk().bodyText()
                .contains("\"kid\"").doesNotContain("\"d\"");
    }

    @Test
    void unknownSceneIsNotFound() {
        assertThat(mvc.get().uri("/api/scenes/" + UUID.randomUUID()))
                .hasStatus(404)
                .bodyJson().extractingPath("$.title").isEqualTo("Cena não encontrada");
    }
}
