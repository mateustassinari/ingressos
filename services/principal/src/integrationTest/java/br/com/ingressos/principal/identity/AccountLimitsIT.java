package br.com.ingressos.principal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.PrincipalIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Quantas senhas errar e quantas contas criar. Cada teste usa endereços só dele. */
@PrincipalIntegrationTest
@TestPropertySource(properties = {"identity.limits.registrations.limit=3", "identity.limits.wrong-passwords.per-network=12"})
class AccountLimitsIT {

    private static final String PASSWORD = "Ingressos!2027";
    private static final String CPF = "52998224725";

    @Autowired
    private MockMvcTester mvc;

    private final String home = address();
    private final String elsewhere = address();
    private final String email = "ana-" + UUID.randomUUID() + "@exemplo.com";

    @Test
    void fifthWrongPasswordIsTheLastOne() {
        for (int i = 0; i < 5; i++) {
            assertThat(login(email, "Errada!12345", home)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        MvcTestResult refused = login(email.toUpperCase(Locale.ROOT) + " ", "Errada!12345", home);

        assertThat(refused).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(Long.parseLong(String.valueOf(refused.getResponse().getHeader("Retry-After")))).isBetween(890L, 900L);
        assertThat(body(refused)).contains("Muitas tentativas").doesNotContain("ana-");
    }

    /** Alguém erra a senha da Ana de propósito; a Ana, na casa dela, entra normalmente. */
    @Test
    void nobodyCanLockSomeoneElseOut() {
        String owner = registeredOwner();
        for (int i = 0; i < 8; i++) {
            login(owner, "Errada!12345", elsewhere);
        }

        assertThat(login(owner, PASSWORD, elsewhere)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(login(owner, PASSWORD, home)).hasStatus(HttpStatus.OK);
    }

    @Test
    void rightPasswordStartsTheCountOverAndIsNotCounted() {
        String owner = registeredOwner();
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 3; i++) {
                assertThat(login(owner, "Errada!12345", home)).hasStatus(HttpStatus.UNAUTHORIZED);
            }
            assertThat(login(owner, PASSWORD, home)).hasStatus(HttpStatus.OK);
        }
        // Foram 9 erros na rede. Se os 3 acertos contassem, o limite de 12 já teria chegado.
        assertThat(login(owner, "Errada!12345", home)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    /** Uma senha comum testada em muitas contas não passa do limite de nenhuma, mas passa do da rede. */
    @Test
    void manyAccountsFromTheSameNetworkAreLimitedTogether() {
        for (int i = 0; i < 12; i++) {
            assertThat(login(i + "-" + email, "Senha!123456", home)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        assertThat(login("outra-" + email, "Senha!123456", home)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(login("outra-" + email, "Senha!123456", elsewhere)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void simultaneousGuessesDoNotSlipThrough() throws Exception {
        int guesses = 30;
        var start = new CyclicBarrier(guesses);
        List<Future<MvcTestResult>> results = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < guesses; i++) {
                results.add(executor.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    return login(email, "Errada!12345", home);
                }));
            }
        }
        int tried = 0;
        for (var result : results) {
            tried += result.get().getResponse().getStatus() == 401 ? 1 : 0;
        }
        assertThat(tried).isLessThanOrEqualTo(5);
    }

    @Test
    void accountsFromTheSameNetworkAreLimited() {
        for (int i = 0; i < 3; i++) {
            assertThat(register(i + "-" + email, home).getResponse().getStatus()).isNotEqualTo(429);
        }

        assertThat(register("mais-" + email, home)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(register("mais-" + email, elsewhere).getResponse().getStatus()).isNotEqualTo(429);
    }

    /** O cabeçalho é escrito pelo cliente: trocar o endereço nele não pode zerar a contagem. */
    @Test
    void forwardedHeaderIsIgnored() {
        for (int i = 0; i < 5; i++) {
            login(email, "Errada!12345", home);
        }

        assertThat(mvc.post().uri("/accounts/login").header("X-Forwarded-For", elsewhere)
                .contentType(MediaType.APPLICATION_JSON).content(credentials(email, "Errada!12345"))
                .with(request -> {
                    request.setRemoteAddr(home);
                    return request;
                }).exchange()).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    }

    private static String owner;

    /** Uma conta só para a classe inteira: o CPF é único. */
    private String registeredOwner() {
        if (owner == null) {
            owner = "dona-" + UUID.randomUUID() + "@exemplo.com";
            assertThat(register(owner, address(), "11144477735")).hasStatus(HttpStatus.CREATED);
        }
        return owner;
    }

    private MvcTestResult register(String address, String from) {
        return register(address, from, CPF);
    }

    private MvcTestResult register(String address, String from, String cpf) {
        return mvc.post().uri("/accounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "Ana Exemplo", "email": "%s", "password": "%s", "cpf": "%s"}
                """.formatted(address, PASSWORD, cpf)).with(request -> {
                    request.setRemoteAddr(from);
                    return request;
                }).exchange();
    }

    private MvcTestResult login(String address, String password, String from) {
        return mvc.post().uri("/accounts/login").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(address, password)).with(request -> {
                    request.setRemoteAddr(from);
                    return request;
                }).exchange();
    }

    private static String credentials(String address, String password) {
        return "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(address, password);
    }

    /** Um endereço IPv6 de uma rede que nenhum outro teste usa. */
    private static String address() {
        String random = UUID.randomUUID().toString().replace("-", "");
        return "2001:db8:" + random.substring(0, 4) + ":" + random.substring(4, 8) + "::1";
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
