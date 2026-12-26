package br.com.ingressos.queue;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.queue.application.CallingService;
import br.com.ingressos.queue.domain.EventDayId;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.text.ParseException;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** O token de quem confirmou presença: o que ele diz, até quando vale e o que acontece depois (ADR 14). */
@QueueIntegrationTest
class AdmissionIT {

    private static final Duration VALIDITY = Duration.ofMinutes(10);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StubIdentity identity;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private CallingService calling;

    private final UUID day = UUID.randomUUID();
    private final UUID ana = UUID.randomUUID();

    @BeforeEach
    void openSales() {
        clock.reset();
        jdbc.sql("INSERT INTO waiting_room (event_day_id, opens_at, sales_open_at) VALUES (:id, :opens, :sales)")
                .param("id", day).param("opens", Timestamp.from(clock.instant().minusSeconds(3600)))
                .param("sales", Timestamp.from(clock.instant())).update();
        waiting(ana);
    }

    /** O relógio adiantado deixaria lugares e tokens valendo no futuro para os outros testes. */
    @AfterEach
    void clearLine() {
        clock.reset();
        jdbc.sql("DELETE FROM queue_position").update();
        jdbc.sql("DELETE FROM used_verification_token").update();
    }

    @Test
    void confirmingPresenceGivesATokenForThisAccountAndEventDay() throws Exception {
        assertThat(this.<String>read(place(ana), "$.admissionToken")).as("esperando").isNull();
        calling.callNext(new EventDayId(day));
        assertThat(this.<String>read(place(ana), "$.admissionToken")).as("chamada, sem confirmar").isNull();

        MvcTestResult confirmed = confirm(ana);

        SignedJWT token = verified(read(confirmed, "$.admissionToken"));
        var claims = token.getJWTClaimsSet();
        assertThat(claims.getIssuer()).isEqualTo("ingressos-queue");
        assertThat(claims.getAudience()).containsExactly("ingressos-inventory");
        assertThat(claims.getSubject()).isEqualTo(ana.toString());
        assertThat(claims.getClaim("event_day_id")).isEqualTo(day.toString());
        assertThat(claims.getJWTID()).isEqualTo(positionId(ana).toString());
        assertThat(claims.getExpirationTime())
                .isEqualTo(Date.from(clock.instant().plus(VALIDITY).truncatedTo(ChronoUnit.SECONDS)));
        assertThat(claims.getClaims()).containsOnlyKeys("iss", "aud", "sub", "event_day_id", "jti", "iat", "exp");
        assertThat(this.<Integer>read(confirmed, "$.secondsToReserve")).isBetween(598, 600);
    }

    /** Recarregar a página, confirmar de novo ou entrar de novo devolve o token, sem ganhar tempo. */
    @Test
    void askingAgainKeepsTheDeadline() throws Exception {
        Date deadline = expiration(admit(ana));
        clock.advance(Duration.ofMinutes(4));

        assertThat(expiration(place(ana))).isEqualTo(deadline);
        assertThat(expiration(confirm(ana))).isEqualTo(deadline);
        assertThat(expiration(enter(ana))).isEqualTo(deadline);
        assertThat(this.<Integer>read(place(ana), "$.secondsToReserve")).isBetween(358, 360);
    }

    @Test
    void whoLetsTheTimeRunOutLosesTheTurn() throws Exception {
        admit(ana);
        clock.advance(VALIDITY);

        MvcTestResult place = place(ana);
        assertThat(this.<String>read(place, "$.status")).isEqualTo("DROPPED");
        assertThat(this.<String>read(place, "$.dropReason")).isEqualTo("TIME_OVER");
        assertThat(this.<String>read(place, "$.admissionToken")).isNull();
        assertThat(confirm(ana)).as("confirmar não reabre a vez").hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void whoLetTheTimeRunOutMayReturnAtTheEndOfTheLine() throws Exception {
        admit(ana);
        UUID davi = UUID.randomUUID();
        waiting(davi);
        clock.advance(VALIDITY);

        MvcTestResult again = enter(ana);

        assertThat(again).hasStatus(HttpStatus.CREATED);
        assertThat(this.<Integer>read(again, "$.peopleAhead")).isEqualTo(1);
        assertThat(this.<Integer>read(place(davi), "$.peopleAhead")).isZero();
        assertThat(this.<String>read(again, "$.admissionToken")).isNull();
    }

    /** Dois cliques juntos: os dois recebem o mesmo prazo, e a entrada é contada uma vez. */
    @Test
    void simultaneousConfirmationsAllGetTheToken() throws Exception {
        calling.callNext(new EventDayId(day));
        int clicks = 8;
        var start = new CyclicBarrier(clicks);
        List<Future<MvcTestResult>> results = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < clicks; i++) {
                results.add(executor.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    return confirm(ana);
                }));
            }
        }

        List<Date> deadlines = new ArrayList<>();
        for (var result : results) {
            assertThat(result.get()).hasStatus(HttpStatus.OK);
            deadlines.add(expiration(result.get()));
        }
        assertThat(deadlines).containsOnly(deadlines.getFirst());
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE message_key = :day AND event_type = 'BuyerAdmitted'")
                .param("day", day.toString()).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void queueTokenIsNotALogin() {
        String token = read(admit(ana), "$.admissionToken");

        assertThat(mvc.get().uri("/event-days/" + day + "/queue-position").header("Authorization", "Bearer " + token)
                .exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void anyoneCanReadThePublicKeysAndOnlyThem() {
        assertThat(publicKeys()).contains("\"kid\"").doesNotContain("\"d\"");
    }

    private MvcTestResult admit(UUID account) {
        calling.callNext(new EventDayId(day));
        MvcTestResult confirmed = confirm(account);
        assertThat(confirmed).hasStatus(HttpStatus.OK);
        return confirmed;
    }

    private Date expiration(MvcTestResult result) throws Exception {
        return verified(read(result, "$.admissionToken")).getJWTClaimsSet().getExpirationTime();
    }

    /** Confere a assinatura como o Inventário faria: com a chave que a Fila publica. */
    private SignedJWT verified(String token) throws ParseException, JOSEException {
        SignedJWT jwt = SignedJWT.parse(token);
        var key = JWKSet.parse(publicKeys()).getKeyByKeyId(jwt.getHeader().getKeyID());
        assertThat(jwt.verify(new ECDSAVerifier(key.toECKey()))).isTrue();
        return jwt;
    }

    private String publicKeys() {
        MvcTestResult keys = mvc.get().uri("/.well-known/queue-keys.json").exchange();
        assertThat(keys).hasStatus(HttpStatus.OK);
        return body(keys);
    }

    private void waiting(UUID account) {
        jdbc.sql("""
                INSERT INTO queue_position (id, event_day_id, account_id, status, arrived_at)
                VALUES (:id, :day, :account, 'WAITING', :now)
                """).param("id", UUID.randomUUID()).param("day", day).param("account", account)
                .param("now", Timestamp.from(clock.instant())).update();
    }

    private UUID positionId(UUID account) {
        return jdbc.sql("SELECT id FROM queue_position WHERE account_id = :account").param("account", account)
                .query(UUID.class).single();
    }

    private MvcTestResult place(UUID account) {
        return mvc.get().uri("/event-days/" + day + "/queue-position").header("Authorization", identity.login(account))
                .exchange();
    }

    private MvcTestResult confirm(UUID account) {
        return mvc.post().uri("/event-days/" + day + "/queue-position/presence")
                .header("Authorization", identity.login(account)).exchange();
    }

    private MvcTestResult enter(UUID account) {
        return mvc.post().uri("/event-days/" + day + "/queue-position")
                .header("Authorization", identity.login(account)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verificationToken\": \"human-" + UUID.randomUUID() + "\"}").exchange();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("TypeParameterUnusedInFormals")
    private <T> T read(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }
}
