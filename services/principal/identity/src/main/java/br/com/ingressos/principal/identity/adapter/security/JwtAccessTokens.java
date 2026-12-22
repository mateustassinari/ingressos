package br.com.ingressos.principal.identity.adapter.security;

import br.com.ingressos.principal.identity.application.AccessTokens;
import br.com.ingressos.principal.identity.domain.AccountId;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Token de login: um JWT assinado com ES256, só com o id da conta (ADRs 8 e 14). */
public final class JwtAccessTokens implements AccessTokens {

    /** Quem emite. O token da fila tem outro emissor: um não serve no lugar do outro. */
    public static final String ISSUER = "ingressos-identity";
    /** Para quem vale: os serviços que recebem o comprador logado. */
    public static final String AUDIENCE = "ingressos-buyer";

    private final JwtEncoder encoder;
    private final String keyId;
    private final Duration validity;
    private final Clock clock;

    public JwtAccessTokens(ECKey signingKey, Duration validity, Clock clock) {
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signingKey)));
        this.keyId = signingKey.getKeyID();
        this.validity = validity;
        this.clock = clock;
    }

    @Override
    public AccessToken issue(AccountId account) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(validity);
        var header = JwsHeader.with(SignatureAlgorithm.ES256).keyId(keyId).build();
        var claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(account.value().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .build();
        return new AccessToken(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), expiresAt);
    }
}
