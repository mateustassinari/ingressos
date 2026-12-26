package br.com.ingressos.inventory;

import static br.com.ingressos.inventory.HoldApi.holdId;
import static br.com.ingressos.inventory.HoldApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Só reserva quem foi chamado pela Fila, na sessão em que foi chamado e dentro do prazo (ADR 14). */
@InventoryIntegrationTest
class AdmissionTokenIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private StubQueue queue;

    private final EventDayId eventDay = EventDayId.random();
    private final UUID ana = UUID.randomUUID();

    @BeforeEach
    void registerStock() {
        clock.reset();
        stock.register(StockFixtures.oneRow(eventDay, 10));
    }

    @AfterEach
    void clockBack() {
        clock.reset();
    }

    @Test
    void holdBelongsToTheAccountInTheToken() {
        MvcTestResult result = reserve(StubQueue.admit(ana, eventDay.value()), "A1");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(jdbc.sql("SELECT buyer_id FROM hold WHERE id = :id").param("id", holdId(result))
                .query(UUID.class).single()).isEqualTo(ana);
    }

    /** Enquanto vale, o mesmo token serve para outra tentativa. */
    @Test
    void tokenWorksUntilItsDeadline() {
        String token = StubQueue.sign(StubQueue.claims(ana, eventDay.value(), clock.instant().plusSeconds(600)).build(),
                StubQueue.KEY);

        assertThat(reserve(token, "A1")).hasStatus(HttpStatus.CREATED);
        clock.advance(Duration.ofMinutes(10));
        assertThat(reserve(token, "A2")).as("dentro da folga dos relógios").hasStatus(HttpStatus.CREATED);
        clock.advance(Duration.ofSeconds(31));
        assertRefused(token);
    }

    @Test
    void inventedTokensAreRefused() throws JOSEException {
        JWTClaimsSet claims = valid().build();

        assertRefused(ana.toString());
        assertRefused("a.b.c");
        // Mesmo identificador de chave, outra chave.
        assertRefused(StubQueue.sign(claims, StubQueue.newKey()));
        assertRefused(new PlainJWT(claims).serialize());
        // Ataque conhecido: usar a chave pública, que todos têm, como segredo de um HMAC.
        var hmac = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("queue-test").build(), claims);
        hmac.sign(new MACSigner(StubQueue.KEY.toPublicJWK().toJSONString().getBytes(StandardCharsets.UTF_8)));
        assertRefused(hmac.serialize());
    }

    /** O conteúdo trocado com a assinatura antiga: o caso de quem edita o token no navegador. */
    @Test
    void editedTokenIsRefused() {
        List<String> mine = List.of(StubQueue.admit(ana, UUID.randomUUID()).split("\\.", 3));
        List<String> wanted = List.of(StubQueue.admit(ana, eventDay.value()).split("\\.", 3));

        assertRefused(mine.get(0) + "." + wanted.get(1) + "." + mine.get(2));
    }

    /** Assinados com a chave certa, mas para outro fim. O token de login é o primeiro caso. */
    @Test
    void tokensForAnotherPurposeAreRefused() {
        assertRefused(StubQueue.sign(valid().issuer("ingressos-identity").build(), StubQueue.KEY));
        assertRefused(StubQueue.sign(valid().audience("ingressos-buyer").build(), StubQueue.KEY));
        assertRefused(StubQueue.sign(valid().expirationTime(null).build(), StubQueue.KEY));
        assertRefused(StubQueue.sign(valid().claim("event_day_id", null).build(), StubQueue.KEY));
        assertRefused(StubQueue.sign(valid().subject("ana").build(), StubQueue.KEY));
    }

    @Test
    void tokenOfAnotherEventDayDoesNotReserveNorRelease() {
        String other = StubQueue.admit(ana, UUID.randomUUID());
        assertRefused(other);

        MvcTestResult mine = reserve(StubQueue.admit(ana, eventDay.value()), "A1");
        assertThat(release(other, holdId(mine))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(jdbc.sql("SELECT status FROM hold WHERE id = :id").param("id", holdId(mine))
                .query(String.class).single()).isEqualTo("ACTIVE");
        assertThat(release(ana.toString(), holdId(mine))).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    /** O pico não chega à Fila: a chave já está em memória. */
    @Test
    void reservingDoesNotCallTheQueue() {
        reserve(StubQueue.admit(ana, eventDay.value()), "A1");
        int before = queue.requests();

        for (int seat = 2; seat <= 10; seat++) {
            assertThat(reserve(StubQueue.admit(UUID.randomUUID(), eventDay.value()), "A" + seat))
                    .hasStatus(HttpStatus.CREATED);
        }

        assertThat(queue.requests()).isEqualTo(before);
    }

    private JWTClaimsSet.Builder valid() {
        return StubQueue.claims(ana, eventDay.value(), clock.instant().plusSeconds(600));
    }

    private void assertRefused(String token) {
        MvcTestResult result = reserve(token, "A9");
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(read(result, "$.title")).isEqualTo("Token da fila inválido");
        assertThat(jdbc.sql("SELECT count(*) FROM hold h JOIN hold_seat hs ON hs.hold_id = h.id JOIN seat s ON s.id = "
                + "hs.seat_id WHERE h.event_day_id = :day AND s.number = 9").param("day", eventDay.value())
                .query(Long.class).single()).isZero();
    }

    private MvcTestResult reserve(String token, String seat) {
        return mvc.post().uri("/event-days/" + eventDay.value() + "/holds")
                .header("X-Admission-Token", token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"section\": \"Cadeira\", \"seats\": [\"" + seat + "\"]}")
                .exchange();
    }

    private MvcTestResult release(String token, UUID hold) {
        return mvc.delete().uri("/holds/" + hold).header("X-Admission-Token", token).exchange();
    }
}
