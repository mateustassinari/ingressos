package br.com.ingressos.principal.identity.adapter.security;

import br.com.ingressos.principal.identity.application.PasswordHasher;
import br.com.ingressos.principal.identity.domain.Password;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** bcrypt, com o nome do algoritmo na frente do hash: trocar de algoritmo não invalida as senhas antigas. */
@Component
class SpringPasswordHasher implements PasswordHasher {

    private static final int MAX_BYTES = 72;

    private final PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

    @Override
    public String hash(Password password) {
        return encoder.encode(password.value());
    }

    /** Nenhuma senha cadastrada passa de 72 bytes; uma tentativa maior nem chega ao bcrypt. */
    @Override
    public boolean matches(String attempt, String hash) {
        boolean tooLong = attempt.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
        return encoder.matches(tooLong ? "" : attempt, hash) && !tooLong;
    }
}
