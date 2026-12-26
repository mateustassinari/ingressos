package br.com.ingressos.queue.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Token da fila (ADR 14). A chave não tem valor padrão: sem ela, a Fila não sobe.
 *
 * @param validity quanto tempo a pessoa tem para reservar depois de confirmar presença
 * @param signingKey par de chaves que assina, em formato JWK
 * @param retiredKeys chaves públicas antigas que ainda conferem tokens já entregues, como conjunto JWK
 * @param generateKey cria um par em memória ao subir, no lugar de {@code signingKey}; só para a máquina local
 */
@ConfigurationProperties("queue.admission")
record AdmissionProperties(Duration validity, String signingKey, String retiredKeys, boolean generateKey) {

    AdmissionProperties {
        if (validity.toSeconds() < 1) {
            throw new IllegalArgumentException("queue.admission.validity precisa ser de pelo menos 1 segundo");
        }
    }

    @Override
    public String toString() {
        return "AdmissionProperties[validity=" + validity + "]";
    }
}
