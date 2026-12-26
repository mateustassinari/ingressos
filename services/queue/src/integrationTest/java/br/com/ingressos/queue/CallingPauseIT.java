package br.com.ingressos.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.ingressos.outbox.OutboxHeaders;
import br.com.ingressos.queue.application.CallingPause;
import br.com.ingressos.queue.application.CallingService;
import br.com.ingressos.queue.application.PspHealthService;
import br.com.ingressos.queue.domain.EventDayId;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

/** A fila com o PSP fora do ar: ninguém é chamado, ninguém perde o lugar, e a volta é aos poucos (ADR 10). */
@QueueIntegrationTest
class CallingPauseIT {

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

    @Autowired
    private PspHealthService psp;

    @Autowired
    private CallingPause pause;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private TransactionTemplate transactions;

    private final UUID day = UUID.randomUUID();
    private final UUID ana = UUID.randomUUID();

    @BeforeEach
    void openSales() {
        clock.reset();
        clean();
        jdbc.sql("INSERT INTO waiting_room (event_day_id, opens_at, sales_open_at) VALUES (:id, :opens, :sales)")
                .param("id", day).param("opens", Timestamp.from(clock.instant().minusSeconds(3600)))
                .param("sales", Timestamp.from(clock.instant())).update();
        waiting(ana);
    }

    @AfterEach
    void clean() {
        clock.reset();
        jdbc.sql("DELETE FROM queue_position").update();
        jdbc.sql("DELETE FROM used_verification_token").update();
        jdbc.sql("UPDATE calling_pause SET paused = false, resumed_at = NULL").update();
    }

    @Test
    void nobodyIsCalledButTheRoomStaysOpen() {
        pspFell();

        assertThat(calling.roomsToCall()).isEmpty();
        assertThat(call()).isZero();
        MvcTestResult place = place(ana);
        assertThat(this.<Boolean>read(place, "$.paused")).isTrue();
        assertThat(this.<String>read(place, "$.status")).isEqualTo("WAITING");
        assertThat(enter(UUID.randomUUID())).hasStatus(HttpStatus.CREATED);
    }

    /** O prazo não corre na pausa, nem se ela durar horas, e volta inteiro no fim. */
    @Test
    void calledPersonKeepsTheTurnAndGetsTheWholeWindowAgain() {
        call();
        clock.advance(Duration.ofSeconds(117));
        pspFell();
        clock.advance(Duration.ofHours(1));
        assertThat(calling.expireCalls()).isZero();
        assertThat(this.<Integer>read(place(ana), "$.secondsToConfirm")).isEqualTo(120);

        MvcTestResult refused = confirm(ana);
        assertThat(refused).hasStatus(HttpStatus.CONFLICT);
        assertThat(this.<String>read(refused, "$.title")).isEqualTo("Fila parada");
        assertThat(this.<String>read(place(ana), "$.status")).isEqualTo("CALLED");

        pspCameBack();
        assertThat(this.<Boolean>read(place(ana), "$.paused")).isFalse();
        clock.advance(Duration.ofSeconds(119));
        assertThat(calling.expireCalls()).isZero();
        assertThat(confirm(ana)).hasStatus(HttpStatus.OK);
    }

    @Test
    void whoAlreadyHasTheTokenGoesOn() {
        call();
        String token = read(confirm(ana), "$.admissionToken");
        assertThat(token).isNotNull();
        pspFell();

        assertThat(confirm(ana)).as("clicar de novo").hasStatus(HttpStatus.OK);
        assertThat(this.<String>read(place(ana), "$.admissionToken")).isNotNull();
    }

    /** A pausa longa não vira crédito: a volta começa em 1 pessoa por segundo e sobe até 5. */
    @Test
    void returnIsGradual() {
        for (int i = 0; i < 200; i++) {
            waiting(UUID.randomUUID());
        }
        assertThat(call()).isEqualTo(5);
        pspFell();
        clock.advance(Duration.ofMinutes(30));
        pspCameBack();
        assertThat(call()).as("no instante da volta").isZero();

        assertThat(callsIn(10)).isEqualTo(11);
        assertThat(callsIn(10)).isEqualTo(21);
        callsIn(20);
        assertThat(callsIn(10)).isEqualTo(50);
    }

    /** O Redpanda entrega o mesmo evento mais de uma vez: um aviso velho não pausa a fila de novo. */
    @Test
    void repeatedNoticeIsIgnored() {
        UUID fell = UUID.randomUUID();
        psp.changed(fell, false);
        pspCameBack();
        psp.changed(fell, false);

        assertThat(pause.current().paused()).isFalse();
    }

    /** Quando a pausa é gravada, quem estava sendo chamado já foi, e ninguém é chamado depois. */
    @Test
    void pauseWaitsForTheCallInProgress() throws Exception {
        var holding = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var caller = executor.submit(() -> transactions.execute(status -> {
                pause.hold();
                holding.countDown();
                try {
                    return release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }));
            assertThat(holding.await(30, TimeUnit.SECONDS)).isTrue();
            var falling = executor.submit(this::pspFell);
            assertThat(pausedWithin(Duration.ofMillis(300))).isFalse();
            release.countDown();
            caller.get();
            falling.get();
        }
        assertThat(pause.current().paused()).isTrue();
    }

    /** Lido do Redpanda, no formato do contrato. Uma mensagem ilegível não impede a seguinte. */
    @Test
    void noticeComesFromThePaymentTopic() throws Exception {
        send("PspHealthChanged", "{ isto não é JSON");
        send("PspHealthChanged", "{}");
        send("OutroEvento", "{}");
        send("PspHealthChanged", contract());
        await().atMost(Duration.ofSeconds(20)).until(() -> pause.current().paused());

        send("PspHealthChanged", contract().replace("false", "true"));
        await().atMost(Duration.ofSeconds(20)).until(() -> !pause.current().paused());
    }

    /** Perder o aviso da volta deixaria a fila parada: com o banco falhando, ele é tentado até dar certo. */
    @Test
    void returnNoticeIsRetriedUntilItWorks() throws Exception {
        pspFell();
        // Toda tentativa de gravar falha. A sequência conta as tentativas: ela não volta atrás com a transação.
        jdbc.sql("CREATE SEQUENCE failed_attempts").update();
        jdbc.sql("""
                CREATE FUNCTION refuse() RETURNS trigger LANGUAGE plpgsql AS
                $$ BEGIN PERFORM nextval('failed_attempts'); RAISE EXCEPTION 'banco com problema'; END $$
                """).update();
        jdbc.sql("CREATE TRIGGER refuse BEFORE UPDATE ON calling_pause FOR EACH ROW EXECUTE FUNCTION refuse()").update();
        try {
            send("PspHealthChanged", contract().replace("false", "true"));
            // Os outros eventos desistem na terceira.
            await().atMost(Duration.ofSeconds(30)).until(() -> jdbc.sql("SELECT last_value FROM failed_attempts")
                    .query(Long.class).single() >= 5);
            assertThat(pause.current().paused()).isTrue();
        } finally {
            jdbc.sql("DROP TRIGGER refuse ON calling_pause").update();
            jdbc.sql("DROP FUNCTION refuse()").update();
            jdbc.sql("DROP SEQUENCE failed_attempts").update();
        }

        await().atMost(Duration.ofSeconds(20)).until(() -> !pause.current().paused());
    }

    private void pspFell() {
        psp.changed(UUID.randomUUID(), false);
    }

    private void pspCameBack() {
        psp.changed(UUID.randomUUID(), true);
    }

    private boolean pausedWithin(Duration time) throws InterruptedException {
        TimeUnit.MILLISECONDS.sleep(time.toMillis());
        return pause.current().paused();
    }

    private int call() {
        return calling.callNext(new EventDayId(day));
    }

    private int callsIn(int seconds) {
        int total = 0;
        for (int i = 0; i < seconds; i++) {
            clock.advance(Duration.ofSeconds(1));
            total += call();
        }
        return total;
    }

    private void waiting(UUID account) {
        jdbc.sql("""
                INSERT INTO queue_position (id, event_day_id, account_id, status, arrived_at)
                VALUES (:id, :day, :account, 'WAITING', :now)
                """).param("id", UUID.randomUUID()).param("day", day).param("account", account)
                .param("now", Timestamp.from(clock.instant())).update();
    }

    private static String contract() throws IOException {
        try (InputStream contract = CallingPauseIT.class.getResourceAsStream("/contracts/psp-health-changed.v1.json")) {
            assertThat(contract).as("arquivo de contrato em libs/testing").isNotNull();
            return new String(contract.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void send(String type, String payload) throws Exception {
        var record = new ProducerRecord<String, String>("payment.events", "psp", payload);
        record.headers().add(OutboxHeaders.EVENT_ID, UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_TYPE, type.getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_VERSION, "1".getBytes(StandardCharsets.UTF_8));
        kafka.send(record).get();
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

    @SuppressWarnings("TypeParameterUnusedInFormals")
    private <T> T read(MvcTestResult result, String path) {
        return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
    }
}
