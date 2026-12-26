package br.com.ingressos.inventory;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A Fila vista pelo Inventário: um endereço com a chave pública e tokens assinados com o par dela. O par é um só para
 * todos os testes, para qualquer um poder assinar sem depender do contexto do Spring.
 */
final class StubQueue implements AutoCloseable {

    static final ECKey KEY = newKey();

    private final HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();

    StubQueue() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        byte[] keys = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        server.createContext("/keys", exchange -> {
            try (exchange) {
                requests.incrementAndGet();
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, keys.length);
                exchange.getResponseBody().write(keys);
            }
        });
        server.start();
    }

    static ECKey newKey() {
        try {
            return new ECKeyGenerator(Curve.P_256).keyID("queue-test").generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    String keysUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/keys";
    }

    int requests() {
        return requests.get();
    }

    /** O token de quem foi chamado. Longo de propósito: os testes adiantam o relógio. */
    static String admit(UUID buyer, UUID eventDay) {
        return sign(claims(buyer, eventDay, Instant.now().plusSeconds(86_400)).build(), KEY);
    }

    static JWTClaimsSet.Builder claims(UUID buyer, UUID eventDay, Instant expiresAt) {
        return new JWTClaimsSet.Builder().issuer("ingressos-queue").audience("ingressos-inventory")
                .subject(buyer.toString()).claim("event_day_id", eventDay.toString())
                .jwtID(UUID.randomUUID().toString()).issueTime(Date.from(Instant.now())).expirationTime(Date.from(expiresAt));
    }

    static String sign(JWTClaimsSet claims, ECKey key) {
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build(), claims);
        try {
            jwt.sign(new ECDSASigner(key));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
