package br.com.ingressos.principal.identity.config;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuração da Identidade. As chaves não têm valor padrão: sem elas, o principal não sobe (ADR 8). */
@ConfigurationProperties("identity")
record IdentityProperties(CpfKeys cpf, Verification cpfVerification, Token token) {

    /**
     * Chaves do CPF, em Base64, com 32 bytes cada.
     *
     * @param activeKey qual das chaves cifra os CPFs novos
     * @param encryptionKeys as chaves que cifram, por identificador; as antigas ficam até o último CPF ser recifrado
     * @param lookupKey a chave do código de busca
     */
    record CpfKeys(String activeKey, Map<String, String> encryptionKeys, String lookupKey) {

        @Override
        public String toString() {
            return "CpfKeys[activeKey=" + activeKey + "]";
        }
    }

    /** O fornecedor falso; {@code available=false} simula a queda dele. */
    record Verification(boolean available) {
    }

    /**
     * Token de login.
     *
     * @param signingKey par de chaves que assina, em formato JWK
     * @param retiredKeys chaves públicas antigas que ainda conferem tokens já entregues, como conjunto JWK
     * @param generateKey cria um par em memória ao subir, no lugar de {@code signingKey}; só para a máquina local
     */
    record Token(Duration validity, String signingKey, String retiredKeys, boolean generateKey) {

        @Override
        public String toString() {
            return "Token[validity=" + validity + "]";
        }
    }
}
