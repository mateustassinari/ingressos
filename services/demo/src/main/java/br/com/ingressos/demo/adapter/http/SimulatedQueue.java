package br.com.ingressos.demo.adapter.http;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * Faz o papel da Fila para os compradores simulados: assina o token de cada um, no mesmo formato (ADR 14). O par de
 * chaves nasce na memória, e só o Inventário no perfil {@code demo} confia nele.
 */
public final class SimulatedQueue {

    private static final Duration VALIDITY = Duration.ofMinutes(10);

    private final ECKey key;
    private final Clock clock;

    public SimulatedQueue(Clock clock) {
        this.clock = clock;
        try {
            this.key = new ECKeyGenerator(Curve.P_256).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.ES256)
                    .keyID(UUID.randomUUID().toString()).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("Todo Java traz a curva P-256", e);
        }
    }

    /** O token de um comprador chamado para uma sessão. */
    public String admit(UUID buyer, UUID eventDayId) {
        Instant now = Instant.now(clock);
        var claims = new JWTClaimsSet.Builder()
                .issuer("ingressos-queue")
                .audience("ingressos-inventory")
                .subject(buyer.toString())
                .claim("event_day_id", eventDayId.toString())
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(VALIDITY)))
                .build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build(), claims);
        try {
            token.sign(new ECDSASigner(key));
        } catch (JOSEException e) {
            throw new IllegalStateException("Não foi possível assinar o token do comprador simulado", e);
        }
        return token.serialize();
    }

    /** Só a parte pública: com ela, o Inventário confere e não assina. */
    public JWKSet publicKeys() {
        return new JWKSet(key.toPublicJWK());
    }
}
