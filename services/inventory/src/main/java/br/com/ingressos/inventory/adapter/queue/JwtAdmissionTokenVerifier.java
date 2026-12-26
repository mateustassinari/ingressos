package br.com.ingressos.inventory.adapter.queue;

import br.com.ingressos.inventory.application.Admission;
import br.com.ingressos.inventory.application.AdmissionCheckUnavailableException;
import br.com.ingressos.inventory.application.AdmissionTokenVerifier;
import br.com.ingressos.inventory.application.InvalidAdmissionTokenException;
import br.com.ingressos.inventory.domain.BuyerId;
import br.com.ingressos.inventory.domain.EventDayId;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/** Confere o JWT que a Fila assina (ADR 14), com a chave pública dela já em memória. */
public final class JwtAdmissionTokenVerifier implements AdmissionTokenVerifier {

    /** O que a Fila escreve no token. O de login tem outro emissor e outro destino: não serve aqui. */
    public static final String ISSUER = "ingressos-queue";
    public static final String AUDIENCE = "ingressos-inventory";
    public static final String EVENT_DAY = "event_day_id";

    private static final Logger log = LoggerFactory.getLogger(JwtAdmissionTokenVerifier.class);

    private final JwtDecoder decoder;

    public JwtAdmissionTokenVerifier(JwtDecoder decoder) {
        this.decoder = decoder;
    }

    /** A mensagem não diz o que está errado no token: isso só ajudaria quem tenta forjar um. */
    @Override
    public Admission verify(String token) {
        if (token.isBlank()) {
            throw new InvalidAdmissionTokenException("Falta o token da fila");
        }
        try {
            Jwt jwt = decoder.decode(token);
            return new Admission(new BuyerId(id(jwt.getSubject())), new EventDayId(id(jwt.getClaimAsString(EVENT_DAY))));
        } catch (BadJwtException | IllegalArgumentException e) {
            throw new InvalidAdmissionTokenException("Token da fila inválido ou vencido");
        } catch (JwtException e) {
            log.warn("Não foi possível conferir o token da fila: {}", e.getMessage());
            throw new AdmissionCheckUnavailableException(e);
        }
    }

    private static UUID id(@Nullable String text) {
        if (text == null) {
            throw new IllegalArgumentException("Token sem um dos ids");
        }
        return UUID.fromString(text);
    }
}
