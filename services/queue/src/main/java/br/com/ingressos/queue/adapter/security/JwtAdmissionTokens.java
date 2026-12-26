package br.com.ingressos.queue.adapter.security;

import br.com.ingressos.queue.application.AdmissionTokens;
import br.com.ingressos.queue.domain.AccountId;
import br.com.ingressos.queue.domain.EventDayId;
import br.com.ingressos.queue.domain.PositionId;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Instant;
import java.util.List;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Token da fila: um JWT assinado com ES256, com a conta e a sessão (ADR 14). */
public final class JwtAdmissionTokens implements AdmissionTokens {

    /** Quem emite. O token de login tem outro emissor: um não serve no lugar do outro. */
    public static final String ISSUER = "ingressos-queue";
    /** Para quem vale: só o Inventário recebe este token. */
    public static final String AUDIENCE = "ingressos-inventory";
    public static final String EVENT_DAY = "event_day_id";

    private final JwtEncoder encoder;
    private final String keyId;

    public JwtAdmissionTokens(ECKey signingKey) {
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signingKey)));
        this.keyId = signingKey.getKeyID();
    }

    /** O id do token é o da posição: liga a reserva ao lugar na fila sem gravar o token inteiro em log. */
    @Override
    public String issue(PositionId positionId, EventDayId eventDayId, AccountId accountId, Instant issuedAt,
            Instant expiresAt) {
        var header = JwsHeader.with(SignatureAlgorithm.ES256).keyId(keyId).build();
        var claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(accountId.value().toString())
                .claim(EVENT_DAY, eventDayId.value().toString())
                .id(positionId.value().toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
