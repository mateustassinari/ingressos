package br.com.ingressos.queue;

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

/** A Identidade vista pela Fila: um endereço com as chaves públicas e tokens assinados com o par delas. */
public final class StubIdentity implements AutoCloseable {

    private final ECKey key;
    private final HttpServer server;
    private volatile boolean available = true;

    StubIdentity() {
        try {
            key = new ECKeyGenerator(Curve.P_256).keyID("identity-test").generate();
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        byte[] keys = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        server.createContext("/keys", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(available ? 200 : 503, available ? keys.length : -1);
                if (available) {
                    exchange.getResponseBody().write(keys);
                }
            }
        });
        server.start();
    }

    String keysUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/keys";
    }

    public void setAvailable(boolean value) {
        available = value;
    }

    /** Cabeçalho de um comprador logado. */
    public String login(UUID account) {
        return "Bearer " + token(account, "ingressos-identity", "ingressos-buyer");
    }

    public String token(UUID account, String issuer, String audience) {
        Instant now = Instant.now();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build(),
                new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject(account.toString())
                        // Longo de propósito: os testes adiantam o relógio.
                        .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(86_400))).build());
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
