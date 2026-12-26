package br.com.ingressos.demo.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** O token do comprador simulado tem o mesmo formato do que a Fila assina. */
class SimulatedQueueTest {

    private static final Instant NOW = Instant.parse("2027-01-10T12:00:00Z");

    private final SimulatedQueue queue = new SimulatedQueue(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void tokenIsVerifiedWithThePublishedKey() throws Exception {
        UUID buyer = UUID.randomUUID();
        UUID eventDay = UUID.randomUUID();

        SignedJWT token = SignedJWT.parse(queue.admit(buyer, eventDay));

        JWK key = queue.publicKeys().getKeyByKeyId(token.getHeader().getKeyID());
        assertThat(token.verify(new ECDSAVerifier(key.toECKey()))).isTrue();
        assertThat(key.isPrivate()).isFalse();
        var claims = token.getJWTClaimsSet();
        assertThat(claims.getIssuer()).isEqualTo("ingressos-queue");
        assertThat(claims.getAudience()).containsExactly("ingressos-inventory");
        assertThat(claims.getSubject()).isEqualTo(buyer.toString());
        assertThat(claims.getClaim("event_day_id")).isEqualTo(eventDay.toString());
        assertThat(claims.getExpirationTime()).isEqualTo(Date.from(NOW.plusSeconds(600)));
    }
}
