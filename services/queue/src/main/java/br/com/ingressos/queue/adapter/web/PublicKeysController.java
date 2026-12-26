package br.com.ingressos.queue.adapter.web;

import com.nimbusds.jose.jwk.JWKSet;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** As chaves públicas com que o Inventário confere o token da fila sem consultar a Fila a cada reserva (ADR 14). */
@RestController
class PublicKeysController {

    private static final Duration CACHE = Duration.ofMinutes(5);

    private final JWKSet keys;

    PublicKeysController(JWKSet admissionPublicKeys) {
        this.keys = admissionPublicKeys;
    }

    @GetMapping("/.well-known/queue-keys.json")
    ResponseEntity<Map<String, Object>> publicKeys() {
        // toJSONObject(true): só a parte pública, mesmo se uma chave privada chegasse até aqui.
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(CACHE).cachePublic())
                .body(keys.toJSONObject(true));
    }
}
