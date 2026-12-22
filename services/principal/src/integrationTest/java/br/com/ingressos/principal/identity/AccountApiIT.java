package br.com.ingressos.principal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.PrincipalIntegrationTest;
import br.com.ingressos.principal.StubCpfVerification;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cadastro, login e a própria conta pela API do principal. */
@PrincipalIntegrationTest
class AccountApiIT {

    private static final String PASSWORD = "Ingressos!2027";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StubCpfVerification verification;

    @Autowired
    private JdbcClient jdbc;

    private final String email = "ana-" + UUID.randomUUID() + "@exemplo.com";
    private final String cpf = randomCpf();

    @AfterEach
    void approveAgain() {
        verification.respondWith(StubCpfVerification.Mode.APPROVE);
    }

    @Test
    void registeredPersonLogsInAndSeesTheOwnAccountWithMaskedCpf() {
        MvcTestResult registered = register(email, PASSWORD, cpf);
        assertThat(registered).hasStatus(HttpStatus.CREATED);

        String token = read(login(email.toUpperCase(Locale.ROOT), PASSWORD), "$.accessToken");
        MvcTestResult me = me("Bearer " + token);

        assertThat(me).hasStatus(HttpStatus.OK);
        assertThat(body(me)).isEqualTo(body(registered));
        assertThat(read(me, "$.cpf"))
                .isEqualTo("***." + cpf.substring(3, 6) + "." + cpf.substring(6, 9) + "-**");
        assertThat(body(registered) + body(me)).doesNotContain(cpf, PASSWORD, "bcrypt");
    }

    @Test
    void databaseNeverHoldsThePlainCpfNorThePassword() {
        register(email, PASSWORD, cpf);

        String row = jdbc.sql("""
                SELECT a::text || encode(cpf_encrypted, 'escape') || encode(cpf_lookup, 'escape')
                FROM identity.account a WHERE email = :email
                """).param("email", email).query(String.class).single();
        assertThat(row).doesNotContain(cpf, PASSWORD).contains("{bcrypt}");
    }

    @Test
    void cpfAndEmailAreUnique() {
        register(email, PASSWORD, cpf);

        MvcTestResult sameCpf = register("outra-" + email, PASSWORD, formatted(cpf));
        MvcTestResult sameEmail = register(email.toUpperCase(Locale.ROOT), PASSWORD, randomCpf());

        assertThat(sameCpf).hasStatus(HttpStatus.CONFLICT);
        assertThat(read(sameCpf, "$.detail")).contains("CPF");
        assertThat(sameEmail).hasStatus(HttpStatus.CONFLICT);
        assertThat(read(sameEmail, "$.detail")).contains("e-mail");
    }

    /** As consultas antes de gravar não bastam: aqui todos passam por elas juntos, e o índice único decide. */
    @Test
    void simultaneousRegistrationsWithTheSameCpfCreateOneAccount() throws Exception {
        int people = 6;
        var start = new CyclicBarrier(people);
        List<Future<MvcTestResult>> results = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < people; i++) {
                String address = i + "-" + email;
                results.add(executor.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    return register(address, PASSWORD, cpf);
                }));
            }
        }
        List<Integer> statuses = new ArrayList<>();
        for (var result : results) {
            statuses.add(result.get().getResponse().getStatus());
        }
        assertThat(statuses).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(jdbc.sql("SELECT count(*) FROM identity.account WHERE email LIKE :email")
                .param("email", "%" + email).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void refusedOrUnverifiedCpfCreatesNoAccount() {
        verification.respondWith(StubCpfVerification.Mode.REFUSE);
        assertThat(register(email, PASSWORD, cpf)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        verification.respondWith(StubCpfVerification.Mode.DOWN);
        assertThat(register(email, PASSWORD, cpf)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);

        verification.respondWith(StubCpfVerification.Mode.APPROVE);
        assertThat(register(email, PASSWORD, cpf)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void loginWorksWithTheCpfVerificationDown() {
        register(email, PASSWORD, cpf);
        verification.respondWith(StubCpfVerification.Mode.DOWN);

        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.OK);
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() {
        register(email, PASSWORD, cpf);

        MvcTestResult wrongPassword = login(email, "Errada!12345");
        MvcTestResult unknown = login("ninguem-" + email, PASSWORD);

        assertThat(wrongPassword).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(unknown).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(body(unknown)).isEqualTo(body(wrongPassword));
    }

    @Test
    void weakPasswordAndInvalidCpfAreRefusedWithoutEchoingThem() {
        MvcTestResult weak = register(email, "semsimbolo", cpf);
        MvcTestResult invalidCpf = register(email, PASSWORD, "12345678900");

        assertThat(weak).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(invalidCpf).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(weak) + body(invalidCpf)).doesNotContain("semsimbolo", "12345678900");
    }

    @Test
    void accountNeedsLogin() {
        MvcTestResult withoutToken = mvc.get().uri("/accounts/me").exchange();

        assertThat(withoutToken).hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .containsHeader("WWW-Authenticate");
        assertThat(me("Bearer inventado")).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.get().uri("/rota-que-ninguem-liberou").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void publishedKeysHaveOnlyThePublicPart() {
        MvcTestResult keys = mvc.get().uri("/.well-known/identity-keys.json").exchange();

        assertThat(keys).hasStatus(HttpStatus.OK);
        assertThat(read(keys, "$.keys[0].kid")).isEqualTo("integration-test");
        assertThat(body(keys)).contains("\"x\"", "\"y\"").doesNotContain("\"d\"");
    }

    private MvcTestResult register(String address, String password, String number) {
        return mvc.post().uri("/accounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "Ana Exemplo", "email": "%s", "password": "%s", "cpf": "%s"}
                """.formatted(address, password, number)).exchange();
    }

    private MvcTestResult login(String address, String password) {
        return mvc.post().uri("/accounts/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(address, password)).exchange();
    }

    private MvcTestResult me(String authorization) {
        return mvc.get().uri("/accounts/me").header("Authorization", authorization).exchange();
    }

    private static String read(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static String formatted(String digits) {
        return digits.substring(0, 3) + "." + digits.substring(3, 6) + "." + digits.substring(6, 9) + "-"
                + digits.substring(9);
    }

    /** CPF inventado com os dígitos verificadores certos. */
    private static String randomCpf() {
        String digits = "%09d".formatted(ThreadLocalRandom.current().nextInt(100_000_000, 900_000_000));
        for (int length = 9; length < 11; length++) {
            int sum = 0;
            for (int i = 0; i < length; i++) {
                sum += (digits.charAt(i) - '0') * (length + 1 - i);
            }
            int rest = 11 - sum % 11;
            digits += rest > 9 ? 0 : rest;
        }
        return digits;
    }
}
