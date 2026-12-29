package br.com.ingressos.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.ingressos.outbox.OutboxHeaders;
import br.com.ingressos.queue.application.CallingService;
import br.com.ingressos.queue.application.SoldOutService;
import br.com.ingressos.queue.domain.Availability;
import br.com.ingressos.queue.domain.EventDayId;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

/** A fila quando os ingressos acabam: para de chamar, guarda quem ainda tem chance e diz "esgotado" aos outros. */
@QueueIntegrationTest
class SoldOutIT {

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
    private SoldOutService soldOut;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private final EventDayId day = new EventDayId(UUID.randomUUID());
    private long revision;

    @BeforeEach
    void openSales() {
        clean();
        jdbc.sql("INSERT INTO waiting_room (event_day_id, opens_at, sales_open_at) VALUES (:id, :opens, :sales)")
                .param("id", day.value()).param("opens", Timestamp.from(clock.instant().minusSeconds(3600)))
                .param("sales", Timestamp.from(clock.instant())).update();
    }

    @AfterEach
    void clean() {
        clock.reset();
        jdbc.sql("DELETE FROM queue_position").update();
        jdbc.sql("DELETE FROM used_verification_token").update();
        jdbc.sql("DELETE FROM availability").update();
    }

    /** Se o aviso do Inventário não chegou, a venda não para. */
    @Test
    void withoutANoticeTheLineMovesAsUsual() {
        people(10);

        assertThat(calling.roomsToCall()).containsExactly(day);
        assertThat(calling.callNext(day)).isEqualTo(5);
        assertThat(soldOut.release(day)).isZero();
    }

    /** Todos os ingressos reservados: ninguém é chamado até um voltar. */
    @Test
    void nobodyIsCalledWithoutTicketsAndTheLineMovesWhenOneReturns() {
        List<UUID> line = people(10);
        notice(0, 100);

        assertThat(calling.roomsToCall()).isEmpty();
        assertThat(calling.callNext(day)).isZero();
        MvcTestResult first = place(line.getFirst());
        assertThat(this.<String>read(first, "$.status")).isEqualTo("WAITING");
        assertThat(this.<Boolean>read(first, "$.noTicketsNow")).isTrue();

        clock.advance(Duration.ofMinutes(10));
        notice(1, 99);
        assertThat(calling.roomsToCall()).containsExactly(day);
        assertThat(calling.callNext(day)).isEqualTo(3);
        assertThat(this.<String>read(place(line.getFirst()), "$.status")).isEqualTo("CALLED");
        assertThat(this.<Boolean>read(place(line.getFirst()), "$.noTicketsNow")).isFalse();
    }

    /** Com 1 vaga, no máximo 3 pessoas por vez: a próxima só depois que alguém confirma ou perde a chamada. */
    @Test
    void fewTicketsMeanFewCalls() {
        List<UUID> line = people(10);
        notice(1, 0);

        assertThat(calling.callNext(day)).isEqualTo(3);
        clock.advance(Duration.ofSeconds(5));
        assertThat(calling.callNext(day)).isZero();

        assertThat(confirm(line.getFirst())).hasStatus(HttpStatus.OK);
        clock.advance(Duration.ofSeconds(5));
        assertThat(calling.callNext(day)).isEqualTo(1);
    }

    /** 2 vagas podem voltar: ficam os 6 primeiros, na ordem, e os outros 4 recebem "esgotado". */
    @Test
    void onlyWhoStillHasAChanceKeepsWaiting() {
        List<UUID> line = people(10);
        notice(0, 2);

        assertThat(soldOut.roomsToRelease()).containsExactly(day);
        assertThat(soldOut.release(day)).isEqualTo(4);
        assertThat(soldOut.release(day)).as("de novo, sem mudança").isZero();

        for (int i = 0; i < 6; i++) {
            MvcTestResult kept = place(line.get(i));
            assertThat(this.<String>read(kept, "$.status")).isEqualTo("WAITING");
            assertThat(this.<Integer>read(kept, "$.peopleAhead")).isEqualTo(i);
        }
        MvcTestResult released = place(line.get(6));
        assertThat(this.<String>read(released, "$.status")).isEqualTo("DROPPED");
        assertThat(this.<String>read(released, "$.dropReason")).isEqualTo("SOLD_OUT");
    }

    /** Quem faltou à chamada está mais atrás do que a ordem de chegada diz: é pelo lugar de agora que a fila é cortada. */
    @Test
    void theCutFollowsThePlaceInLine() {
        List<UUID> line = people(6);
        jdbc.sql("UPDATE queue_position SET moved_to = 9000000000 WHERE account_id = :id").param("id", line.getFirst())
                .update();
        notice(0, 1);

        assertThat(soldOut.release(day)).isEqualTo(3);

        assertThat(this.<String>read(place(line.getFirst()), "$.dropReason")).isEqualTo("SOLD_OUT");
        assertThat(this.<String>read(place(line.get(3)), "$.status")).isEqualTo("WAITING");
    }

    @Test
    void whenEverythingIsPaidNobodyIsLeftWaiting() {
        people(10);
        // Quem já foi chamado mantém a vez.
        calling.callNext(day);
        notice(0, 0);

        assertThat(soldOut.release(day)).isEqualTo(5);

        assertThat(soldOut.roomsToRelease()).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM queue_position WHERE status = 'CALLED'").query(Integer.class).single())
                .isEqualTo(5);
        assertThat(this.<Boolean>read(mvc.get().uri("/event-days/" + day.value() + "/waiting-room").exchange(),
                "$.soldOut")).isTrue();
    }

    /** Uma fila maior que um lote é liberada inteira. */
    @Test
    void aLongLineIsReleasedInBatches() {
        jdbc.sql("""
                INSERT INTO queue_position (id, event_day_id, account_id, status, arrived_at)
                SELECT gen_random_uuid(), :day, gen_random_uuid(), 'WAITING', :now FROM generate_series(1, 5000)
                """).param("day", day.value()).param("now", Timestamp.from(clock.instant())).update();
        notice(0, 100);

        assertThat(soldOut.release(day)).isEqualTo(4_700);
    }

    /** Quem chega e não teria chance é avisado na porta; quem tem um lugar continua com ele. */
    @Test
    void whoArrivesWithoutAChanceIsToldRightAway() {
        List<UUID> line = people(2);
        notice(0, 1);
        UUID bia = UUID.randomUUID();
        UUID davi = UUID.randomUUID();

        assertThat(enter(bia)).as("a terceira ainda tem chance").hasStatus(HttpStatus.CREATED);
        MvcTestResult refused = enter(davi);

        assertThat(refused).hasStatus(HttpStatus.CONFLICT);
        assertThat(this.<String>read(refused, "$.title")).isEqualTo("Esgotado");
        assertThat(this.<String>read(refused, "$.detail")).contains("desistência");
        assertThat(place(davi)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(enter(line.getFirst())).hasStatus(HttpStatus.OK);
    }

    @Test
    void whoWasReleasedMayComeBackIfTicketsReturn() {
        UUID ana = people(1).getFirst();
        notice(0, 0);
        soldOut.release(day);
        assertThat(this.<String>read(enter(ana), "$.detail")).isEqualTo("Os ingressos desta sessão esgotaram.");

        notice(4, 0);

        assertThat(enter(ana)).hasStatus(HttpStatus.CREATED);
    }

    /** O Redpanda pode entregar um aviso de novo, depois do seguinte. */
    @Test
    void anOldNoticeIsIgnored() {
        people(1);
        soldOut.availabilityChanged(day, 8, new Availability(4, 0));
        soldOut.availabilityChanged(day, 7, new Availability(0, 0));

        assertThat(soldOut.roomsToRelease()).isEmpty();
        assertThat(calling.callNext(day)).isEqualTo(1);
    }

    /** Lido do Redpanda, no formato do contrato, mesmo antes de a sessão ser publicada. Uma ilegível não atrapalha. */
    @Test
    void noticeComesFromTheInventoryTopic() throws Exception {
        UUID contractDay = UUID.fromString(JsonPath.read(contract(), "$.eventDayId"));
        send("AvailabilityChanged", "{ isto não é JSON");
        send("AvailabilityChanged", contract().replace("300", "-1"));
        send("HoldCreated", "{}");
        send("AvailabilityChanged", contract());

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(jdbc.sql("""
                SELECT revision || ' ' || available || ' ' || may_return FROM availability WHERE event_day_id = :id
                """).param("id", contractDay).query(String.class).list()).containsExactly("7 0 300"));
    }

    private void notice(int available, int mayReturn) {
        soldOut.availabilityChanged(day, ++revision, new Availability(available, mayReturn));
    }

    /** {@code count} pessoas verificadas, na ordem de chegada. */
    private List<UUID> people(int count) {
        var accounts = new ArrayList<UUID>();
        for (int i = 0; i < count; i++) {
            UUID account = UUID.randomUUID();
            jdbc.sql("""
                    INSERT INTO queue_position (id, event_day_id, account_id, status, arrived_at)
                    VALUES (:id, :day, :account, 'WAITING', :now)
                    """).param("id", UUID.randomUUID()).param("day", day.value()).param("account", account)
                    .param("now", Timestamp.from(clock.instant())).update();
            accounts.add(account);
        }
        return accounts;
    }

    private static String contract() throws IOException {
        try (InputStream contract = SoldOutIT.class.getResourceAsStream("/contracts/availability-changed.v1.json")) {
            assertThat(contract).as("arquivo de contrato em libs/testing").isNotNull();
            return new String(contract.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void send(String type, String payload) throws Exception {
        var record = new ProducerRecord<String, String>("inventory.events", "sessao", payload);
        record.headers().add(OutboxHeaders.EVENT_ID, UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_TYPE, type.getBytes(StandardCharsets.UTF_8));
        record.headers().add(OutboxHeaders.EVENT_VERSION, "1".getBytes(StandardCharsets.UTF_8));
        kafka.send(record).get();
    }

    private MvcTestResult place(UUID account) {
        return mvc.get().uri("/event-days/" + day.value() + "/queue-position")
                .header("Authorization", identity.login(account)).exchange();
    }

    private MvcTestResult confirm(UUID account) {
        return mvc.post().uri("/event-days/" + day.value() + "/queue-position/presence")
                .header("Authorization", identity.login(account)).exchange();
    }

    private MvcTestResult enter(UUID account) {
        return mvc.post().uri("/event-days/" + day.value() + "/queue-position")
                .header("Authorization", identity.login(account)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verificationToken\": \"human-" + UUID.randomUUID() + "\"}").exchange();
    }

    @SuppressWarnings("TypeParameterUnusedInFormals")
    private <T> T read(MvcTestResult result, String path) {
        return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
    }
}
