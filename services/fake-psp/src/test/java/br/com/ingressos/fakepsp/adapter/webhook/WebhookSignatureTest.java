package br.com.ingressos.fakepsp.adapter.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WebhookSignatureTest {

    /** Vetor conhecido, calculado fora do Java; o principal confere o mesmo valor ao verificar. */
    @Test
    void signsTimestampAndBodyWithHmacSha256() {
        assertThat(WebhookSignature.header("segredo", 1_700_000_000L, "{\"status\":\"APPROVED\"}"))
                .isEqualTo("t=1700000000,v1=89e0578141f96454eed163a0e7aa4b04cbf6be00b6dcfa14d59f9e28ee7f7c26");
    }
}
