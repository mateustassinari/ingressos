package br.com.ingressos.queue;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.queue.application.CallingService;
import br.com.ingressos.queue.domain.EventDayId;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** A chamada: ordem, ritmo, prazo de presença e segunda chance. Cada teste tem a própria sessão. */
@QueueIntegrationTest
class CallingIT {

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

    private UUID day;

    @BeforeEach
    void openSales() {
        clock.reset();
        day = room(Duration.ZERO);
    }

    /** As chamadas em aberto de um teste não podem vencer no meio do outro. */
    @AfterEach
    void clearLine() {
        jdbc.sql("DELETE FROM queue_position").update();
    }

    @Test
    void peopleAreCalledInOrderAtThePace() {
        List<UUID> people = line(12);

        assertThat(call()).isEqualTo(5);
        assertThat(called()).containsExactlyElementsOf(people.subList(0, 5));
        assertThat(call()).as("no mesmo instante").isZero();
        assertThat(this.<Integer>read(place(people.get(5)), "$.peopleAhead")).isZero();
        assertThat(this.<Integer>read(place(people.get(7)), "$.peopleAhead")).isEqualTo(2);

        clock.advance(Duration.ofMillis(200));
        assertThat(call()).isEqualTo(1);
        clock.advance(Duration.ofSeconds(1));
        assertThat(call()).isEqualTo(5);
        clock.advance(Duration.ofSeconds(1));
        assertThat(call()).as("só restava uma pessoa").isEqualTo(1);
        assertThat(events("QueuePositionCalled")).isEqualTo(12);
    }

    @Test
    void nobodyIsCalledBeforeTheSaleOpens() {
        UUID later = room(Duration.ofMinutes(5));
        person(later, "WAITING");
        person(day, "WAITING");

        assertThat(calling.roomsToCall()).contains(new EventDayId(day)).doesNotContain(new EventDayId(later));

        clock.advance(Duration.ofMinutes(5));
        assertThat(calling.roomsToCall()).contains(new EventDayId(later));
    }

    @Test
    void eachRoomHasItsOwnPace() {
        UUID other = room(Duration.ZERO);
        line(8);
        for (int i = 0; i < 8; i++) {
            person(other, "WAITING");
        }

        assertThat(call()).isEqualTo(5);
        assertThat(calling.callNext(new EventDayId(other))).isEqualTo(5);
    }

    /** Quem ainda não foi verificado não para a fila, e é o próximo assim que for. */
    @Test
    void pendingPersonIsSkippedAndCalledOnceVerified() {
        UUID pending = person(day, "PENDING");
        List<UUID> people = line(8);

        call();
        assertThat(called()).containsExactlyElementsOf(people.subList(0, 5));
        assertThat(this.<Integer>read(place(people.get(5)), "$.peopleAhead")).as("a pendente ainda está à frente")
                .isEqualTo(1);

        jdbc.sql("UPDATE queue_position SET status = 'WAITING' WHERE account_id = :id").param("id", pending).update();
        clock.advance(Duration.ofMillis(200));
        call();
        assertThat(called()).contains(pending);
    }

    @Test
    void calledPersonConfirmsAndIsAdmitted() {
        UUID ana = line(1).getFirst();
        assertThat(confirm(ana)).as("antes da chamada").hasStatus(HttpStatus.CONFLICT);
        call();

        clock.advance(Duration.ofSeconds(2));
        MvcTestResult place = place(ana);
        assertThat(this.<String>read(place, "$.status")).isEqualTo("CALLED");
        assertThat(this.<Integer>read(place, "$.secondsToConfirm")).isEqualTo(118);

        // No último instante ainda dá tempo.
        clock.advance(Duration.ofSeconds(118));
        calling.expireCalls();
        MvcTestResult confirmed = confirm(ana);
        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(this.<String>read(confirmed, "$.status")).isEqualTo("ADMITTED");
        assertThat(confirm(ana)).as("repetir não muda nada").hasStatus(HttpStatus.OK);
        assertThat(events("BuyerAdmitted")).isEqualTo(1);

        clock.advance(Duration.ofMinutes(5));
        calling.expireCalls();
        assertThat(this.<String>read(place(ana), "$.status")).as("o prazo de presença não vale mais").isEqualTo("ADMITTED");
    }

    /** O prazo vale mesmo antes de a tarefa tratar a chamada vencida. */
    @Test
    void lateConfirmationIsRefused() {
        UUID ana = line(1).getFirst();
        call();
        clock.advance(Duration.ofMinutes(2).plusMillis(1));

        assertThat(confirm(ana)).hasStatus(HttpStatus.CONFLICT);
        assertThat(events("BuyerAdmitted")).isZero();
        assertThat(this.<Integer>read(place(ana), "$.secondsToConfirm")).isZero();
    }

    /** No teste, o recuo é de 3 pessoas. */
    @Test
    void absentPersonGoesBackAFewPlacesAndIsCalledAgain() {
        List<UUID> people = line(10);
        UUID ana = people.getFirst();
        call();
        people.subList(1, 5).forEach(this::confirm);

        clock.advance(Duration.ofMinutes(2).plusMillis(1));
        assertThat(calling.expireCalls()).isEqualTo(1);

        MvcTestResult place = place(ana);
        assertThat(this.<String>read(place, "$.status")).isEqualTo("WAITING");
        assertThat(this.<Boolean>read(place, "$.lastChance")).isTrue();
        assertThat(this.<Integer>read(place, "$.peopleAhead")).isEqualTo(3);
        assertThat(this.<Integer>read(place(people.get(7)), "$.peopleAhead")).isEqualTo(2);
        assertThat(this.<Integer>read(place(people.get(8)), "$.peopleAhead")).as("ficou atrás da Ana").isEqualTo(4);
        assertThat(events("QueuePositionRequeued")).isEqualTo(1);

        assertThat(call()).isEqualTo(6);
        assertThat(this.<String>read(place(ana), "$.status")).isEqualTo("CALLED");
        assertThat(confirm(ana)).hasStatus(HttpStatus.OK);
    }

    @Test
    void absentPersonWithFewPeopleBehindGoesToTheEndButAheadOfNewArrivals() {
        List<UUID> people = line(6);
        call();
        people.subList(1, 5).forEach(this::confirm);
        clock.advance(Duration.ofMinutes(2).plusMillis(1));
        calling.expireCalls();

        UUID late = person(day, "WAITING");

        assertThat(this.<Integer>read(place(people.get(5)), "$.peopleAhead")).isZero();
        assertThat(this.<Integer>read(place(people.getFirst()), "$.peopleAhead")).isEqualTo(1);
        assertThat(this.<Integer>read(place(late), "$.peopleAhead")).isEqualTo(2);
    }

    @Test
    void secondAbsenceLosesThePlace() {
        UUID ana = line(1).getFirst();
        for (int i = 0; i < 2; i++) {
            call();
            clock.advance(Duration.ofMinutes(2).plusMillis(1));
            calling.expireCalls();
        }

        MvcTestResult place = place(ana);
        assertThat(this.<String>read(place, "$.status")).isEqualTo("DROPPED");
        assertThat(this.<String>read(place, "$.dropReason")).isEqualTo("ABSENT");
        assertThat(events("QueuePositionRequeued")).isEqualTo(1);
        assertThat(events("QueuePositionDropped")).isEqualTo(1);
        clock.advance(Duration.ofSeconds(5));
        assertThat(call()).isZero();
    }

    /** Várias instâncias da Fila chamando juntas não aceleram o ritmo nem chamam alguém duas vezes. */
    @Test
    void simultaneousCallersKeepThePace() throws Exception {
        line(60);
        int callers = 8;
        var start = new CyclicBarrier(callers);
        List<Future<Integer>> results = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < callers; i++) {
                results.add(executor.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    int total = 0;
                    for (int j = 0; j < 5; j++) {
                        total += call();
                    }
                    return total;
                }));
            }
        }
        int total = 0;
        for (var result : results) {
            total += result.get();
        }
        assertThat(total).isEqualTo(5);
        assertThat(called()).hasSize(5);
        assertThat(events("QueuePositionCalled")).isEqualTo(5);
    }

    private int call() {
        return calling.callNext(new EventDayId(day));
    }

    private UUID room(Duration salesOpenIn) {
        UUID id = UUID.randomUUID();
        var sales = clock.instant().plus(salesOpenIn);
        jdbc.sql("INSERT INTO waiting_room (event_day_id, opens_at, sales_open_at) VALUES (:id, :opens, :sales)")
                .param("id", id).param("opens", Timestamp.from(sales.minusSeconds(3600)))
                .param("sales", Timestamp.from(sales)).update();
        return id;
    }

    /** Pessoas já verificadas, na ordem de chegada. */
    private List<UUID> line(int people) {
        List<UUID> accounts = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            accounts.add(person(day, "WAITING"));
        }
        return accounts;
    }

    private UUID person(UUID room, String status) {
        UUID account = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO queue_position (id, event_day_id, account_id, status, arrived_at)
                VALUES (:id, :day, :account, :status, :now)
                """).param("id", UUID.randomUUID()).param("day", room).param("account", account)
                .param("status", status).param("now", Timestamp.from(clock.instant())).update();
        return account;
    }

    private List<UUID> called() {
        return jdbc.sql("SELECT account_id FROM queue_position WHERE event_day_id = :day AND status = 'CALLED' ORDER BY number")
                .param("day", day).query(UUID.class).list();
    }

    private long events(String type) {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE message_key = :day AND event_type = :type")
                .param("day", day.toString()).param("type", type).query(Long.class).single();
    }

    private MvcTestResult place(UUID account) {
        return mvc.get().uri("/event-days/" + day + "/queue-position").header("Authorization", identity.login(account))
                .exchange();
    }

    private MvcTestResult confirm(UUID account) {
        return mvc.post().uri("/event-days/" + day + "/queue-position/presence")
                .header("Authorization", identity.login(account)).exchange();
    }

    @SuppressWarnings("TypeParameterUnusedInFormals")
    private <T> T read(MvcTestResult result, String path) {
        return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
    }
}
