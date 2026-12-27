package br.com.ingressos.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.ingressos.queue.application.WaitingRoomService;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Entrar na sala, manter o lugar e a verificação humana (ADRs 6 e 7). Cada teste tem a própria sessão. */
@QueueIntegrationTest
class WaitingRoomIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StubIdentity identity;

    @Autowired
    private StubHumanVerification verification;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private WaitingRoomService waitingRooms;

    private final UUID day = UUID.randomUUID();
    private final UUID ana = UUID.randomUUID();
    private final UUID davi = UUID.randomUUID();
    private Instant opensAt;

    @BeforeEach
    void openRoom() {
        clock.reset();
        opensAt = clock.instant();
        jdbc.sql("INSERT INTO waiting_room (event_day_id, opens_at, sales_open_at) VALUES (:day, :opens, :sales)").param("day", day)
                .param("opens", Timestamp.from(opensAt)).param("sales", Timestamp.from(opensAt.plusSeconds(3600)))
                .update();
    }

    @AfterEach
    void identityBack() {
        identity.setAvailable(true);
    }

    @Test
    void personEntersAndIsVerified() {
        MvcTestResult entered = enter(ana, human());

        assertThat(entered).hasStatus(HttpStatus.CREATED);
        assertThat(this.<Integer>read(entered, "$.peopleAhead")).isZero();
        awaitStatus(ana, "WAITING");
        assertThat(this.<Boolean>read(place(ana), "$.needsVerification")).isFalse();
        assertThat(this.<Integer>read(place(ana), "$.askAgainInSeconds")).isEqualTo(5);
    }

    /** A resposta sai com a verificação ainda em andamento, e a demora de um não passa o outro na frente. */
    @Test
    void slowVerificationDoesNotChangeTheOrder() {
        String slow = "slow-" + UUID.randomUUID();
        MvcTestResult entered = enter(ana, slow);
        enter(davi, human());
        awaitStatus(davi, "WAITING");

        assertThat(this.<String>read(entered, "$.status")).isEqualTo("PENDING");
        assertThat(this.<Integer>read(place(davi), "$.peopleAhead")).isEqualTo(1);

        verification.answer(slow);
        awaitStatus(ana, "WAITING");
        assertThat(this.<Integer>read(place(ana), "$.peopleAhead")).isZero();
        assertThat(this.<Integer>read(place(davi), "$.peopleAhead")).isEqualTo(1);
    }

    @Test
    void enteringAgainKeepsTheSamePlace() {
        enter(ana, human());
        enter(davi, human());

        MvcTestResult again = enter(ana, human());

        assertThat(again).hasStatus(HttpStatus.OK);
        assertThat(this.<Integer>read(again, "$.peopleAhead")).isZero();
        assertThat(positions()).isEqualTo(2);
    }

    @Test
    void simultaneousRequestsOfTheSameAccountGetOnePlace() throws Exception {
        List<MvcTestResult> results = together(10, i -> () -> enter(ana, human()));

        assertThat(results).extracting(r -> r.getResponse().getStatus()).containsOnlyOnce(201).containsOnly(200, 201);
        assertThat(positions()).isEqualTo(1);
        assertThat(events()).isEqualTo(1);
    }

    @Test
    void simultaneousArrivalsGetDistinctPlacesWithoutGapsInTheCount() throws Exception {
        int people = 40;
        List<UUID> accounts = LongStream.range(0, people).mapToObj(i -> UUID.randomUUID()).toList();

        List<MvcTestResult> results = together(people, i -> () -> enter(accounts.get(i), human()));

        assertThat(results).allSatisfy(r -> assertThat(r).hasStatus(HttpStatus.CREATED));
        List<Integer> ahead = accounts.stream().map(a -> this.<Integer>read(place(a), "$.peopleAhead")).toList();
        assertThat(ahead).containsExactlyInAnyOrderElementsOf(LongStream.range(0, people).mapToObj(i -> (int) i).toList());
    }

    @Test
    void refusedPersonLosesThePlaceAndMayReturnAtTheEnd() {
        enter(ana, "robot-" + UUID.randomUUID());
        enter(davi, human());
        awaitStatus(ana, "DROPPED");
        assertThat(this.<String>read(place(ana), "$.dropReason")).isEqualTo("NOT_HUMAN");
        assertThat(this.<Integer>read(place(davi), "$.peopleAhead")).isZero();

        MvcTestResult returned = enter(ana, human());

        assertThat(returned).hasStatus(HttpStatus.CREATED);
        assertThat(this.<Integer>read(returned, "$.peopleAhead")).isEqualTo(1);
    }

    /** Fornecedor fora do ar: ninguém perde o lugar, e a página é avisada para mandar outro token. */
    @Test
    void placeIsKeptWhileTheVerificationIsDown() {
        enter(ana, "down-" + UUID.randomUUID());
        enter(davi, human());
        await().atMost(Duration.ofSeconds(5)).until(() -> this.<Boolean>read(place(ana), "$.needsVerification"));
        assertThat(this.<String>read(place(ana), "$.status")).isEqualTo("PENDING");

        MvcTestResult retried = enter(ana, human());

        assertThat(retried).hasStatus(HttpStatus.OK);
        awaitStatus(ana, "WAITING");
        assertThat(this.<Integer>read(place(ana), "$.peopleAhead")).isZero();
    }

    /** Vencer não prova que é robô: a Ana continua na frente do Davi e manda outro token. */
    @Test
    void placeIsKeptWhenTheTokenExpires() {
        enter(ana, "expired-" + UUID.randomUUID());
        enter(davi, human());
        await().atMost(Duration.ofSeconds(5)).until(() -> this.<Boolean>read(place(ana), "$.needsVerification"));
        assertThat(this.<String>read(place(ana), "$.status")).isEqualTo("PENDING");

        assertThat(enter(ana, human())).hasStatus(HttpStatus.OK);

        awaitStatus(ana, "WAITING");
        assertThat(this.<Integer>read(place(ana), "$.peopleAhead")).isZero();
    }

    /** O serviço caiu no meio, ou o fornecedor sumiu: outra verificação assume, e a antiga não vale mais. */
    @Test
    void abandonedVerificationIsReplacedAndItsLateAnswerIsIgnored() {
        String lost = "slow-robot-" + UUID.randomUUID();
        enter(ana, lost);
        assertThat(this.<Boolean>read(place(ana), "$.needsVerification")).isFalse();

        clock.advance(Duration.ofSeconds(61));
        assertThat(this.<Boolean>read(place(ana), "$.needsVerification")).isTrue();
        String current = "slow-" + UUID.randomUUID();
        enter(ana, current);
        verification.answer(lost);

        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2))
                .until(() -> this.<String>read(place(ana), "$.status").equals("PENDING"));
        verification.answer(current);
        awaitStatus(ana, "WAITING");
    }

    @Test
    void verificationTokenServesOneEntryOnly() {
        String token = human();
        enter(ana, token);

        MvcTestResult reused = enter(davi, token);

        assertThat(reused).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(place(davi)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(events()).isEqualTo(1);
        // A mesma pessoa repetindo o pedido, como numa rede ruim, recebe o próprio lugar.
        assertThat(enter(ana, token)).hasStatus(HttpStatus.OK);
    }

    @Test
    void usedTokensAreForgottenAfterTheyExpire() {
        enter(ana, human());
        long before = usedTokens();

        clock.advance(Duration.ofMinutes(4));
        waitingRooms.forgetExpiredTokens();
        assertThat(usedTokens()).isEqualTo(before);

        clock.advance(Duration.ofMinutes(2));
        waitingRooms.forgetExpiredTokens();
        assertThat(usedTokens()).isZero();
    }

    /** 60 pedidos por minuto, por conta: a do Davi não é afetada, e quem é barrado mantém o lugar. */
    @Test
    void accountThatAsksTooMuchHasToWait() {
        enter(ana, human());
        for (int i = 1; i < 60; i++) {
            assertThat(place(ana)).hasStatus(HttpStatus.OK);
        }

        MvcTestResult refused = place(ana);

        assertThat(refused).hasStatus(HttpStatus.TOO_MANY_REQUESTS).containsHeader("Retry-After");
        assertThat(enter(ana, human())).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(enter(davi, human())).hasStatus(HttpStatus.CREATED);
        assertThat(this.<Integer>read(place(davi), "$.peopleAhead")).isEqualTo(1);
    }

    @Test
    void nobodyEntersBeforeTheRoomOpens() {
        UUID later = UUID.randomUUID();
        Instant opening = clock.instant().plusSeconds(60);
        jdbc.sql("INSERT INTO waiting_room (event_day_id, opens_at, sales_open_at) VALUES (:day, :opens, :sales)").param("day", later)
                .param("opens", Timestamp.from(opening)).param("sales", Timestamp.from(opening.plusSeconds(60))).update();

        MvcTestResult early = enter(later, ana, human());

        assertThat(early).hasStatus(HttpStatus.CONFLICT);
        assertThat(Instant.parse(this.<String>read(early, "$.opensAt"))).isEqualTo(opening);
        assertThat(this.<Boolean>read(room(later), "$.open")).isFalse();

        clock.advance(Duration.ofSeconds(60));
        assertThat(enter(later, ana, human())).hasStatus(HttpStatus.CREATED);
        assertThat(this.<Boolean>read(room(later), "$.open")).isTrue();
    }

    @Test
    void roomIsPublicButThePlaceNeedsLogin() {
        assertThat(room(day)).hasStatus(HttpStatus.OK);
        assertThat(room(UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri("/event-days/" + day + "/queue-position").exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.post().uri("/event-days/" + day + "/queue-position").contentType(MediaType.APPLICATION_JSON)
                .content("{\"verificationToken\": \"x\"}").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(place(ana)).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** O token de login é conferido por emissor e destino: o da própria fila não serve no lugar dele. */
    @Test
    void tokenForAnotherPurposeIsRefused() {
        assertThat(find("Bearer " + identity.token(ana, "ingressos-queue", "ingressos-buyer")))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(find("Bearer " + identity.token(ana, "ingressos-identity", "ingressos-inventory")))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void loggedPersonStillEntersWithTheIdentityDown() {
        enter(ana, human());
        identity.setAvailable(false);

        assertThat(enter(davi, human())).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void blankOrHugeTokenIsRefused() {
        assertThat(enter(ana, "")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(enter(ana, "a".repeat(2049))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(positions()).isZero();
    }

    @Test
    void arrivalEventDoesNotSayWhoThePersonIs() {
        enter(ana, human());

        String payload = jdbc.sql("SELECT payload FROM outbox WHERE message_key = :day").param("day", day.toString())
                .query(String.class).single();
        assertThat(payload).contains("\"number\"", "\"positionId\"").doesNotContain(ana.toString());
    }

    private static String human() {
        return "human-" + UUID.randomUUID();
    }

    private MvcTestResult enter(UUID account, String token) {
        return enter(day, account, token);
    }

    private MvcTestResult enter(UUID eventDay, UUID account, String token) {
        return mvc.post().uri("/event-days/" + eventDay + "/queue-position")
                .header("Authorization", identity.login(account))
                .contentType(MediaType.APPLICATION_JSON).content("{\"verificationToken\": \"" + token + "\"}").exchange();
    }

    private MvcTestResult place(UUID account) {
        return find(identity.login(account));
    }

    private MvcTestResult find(String authorization) {
        return mvc.get().uri("/event-days/" + day + "/queue-position").header("Authorization", authorization).exchange();
    }

    private MvcTestResult room(UUID eventDay) {
        return mvc.get().uri("/event-days/" + eventDay + "/waiting-room").exchange();
    }

    private void awaitStatus(UUID account, String status) {
        await().atMost(Duration.ofSeconds(5)).pollInterval(Duration.ofMillis(20))
                .until(() -> this.<String>read(place(account), "$.status").equals(status));
    }

    private long positions() {
        return count("SELECT count(*) FROM queue_position WHERE event_day_id::text = :day");
    }

    private long events() {
        return count("SELECT count(*) FROM outbox WHERE message_key = :day");
    }

    private long usedTokens() {
        return jdbc.sql("SELECT count(*) FROM used_verification_token").query(Long.class).single();
    }

    private long count(String sql) {
        return jdbc.sql(sql).param("day", day.toString()).query(Long.class).single();
    }

    @SuppressWarnings("TypeParameterUnusedInFormals")
    private <T> T read(MvcTestResult result, String path) {
        return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
    }

    private interface Requests {
        Callable<MvcTestResult> request(int index);
    }

    private static List<MvcTestResult> together(int people, Requests requests) throws Exception {
        var start = new CyclicBarrier(people);
        List<Future<MvcTestResult>> futures = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < people; i++) {
                Callable<MvcTestResult> request = requests.request(i);
                futures.add(executor.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    return request.call();
                }));
            }
        }
        List<MvcTestResult> results = new ArrayList<>();
        for (var future : futures) {
            results.add(future.get());
        }
        return results;
    }
}
