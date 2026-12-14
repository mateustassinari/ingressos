package br.com.ingressos.principal.payment.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class WebhookSignatureVerifierTest {

    private static final long SIGNED_AT = 1_700_000_000L;
    private static final String BODY = "{\"status\":\"APPROVED\"}";
    /** O mesmo vetor conhecido que o PSP falso confere do lado dele. */
    private static final String HEADER =
            "t=1700000000,v1=89e0578141f96454eed163a0e7aa4b04cbf6be00b6dcfa14d59f9e28ee7f7c26";

    private WebhookSignatureVerifier verifierAt(long epochSeconds) {
        Clock clock = Clock.fixed(Instant.ofEpochSecond(epochSeconds), ZoneOffset.UTC);
        return new WebhookSignatureVerifier("segredo", Duration.ofMinutes(5), clock);
    }

    @Test
    void acceptsTheSignatureOfTheExactBody() {
        assertThat(verifierAt(SIGNED_AT + 60).isValid(HEADER, BODY)).isTrue();
    }

    @Test
    void rejectsAChangedBody() {
        assertThat(verifierAt(SIGNED_AT).isValid(HEADER, "{\"status\":\"DECLINED\"}")).isFalse();
    }

    @Test
    void rejectsAnotherSecret() {
        var other = new WebhookSignatureVerifier("outro", Duration.ofMinutes(5),
                Clock.fixed(Instant.ofEpochSecond(SIGNED_AT), ZoneOffset.UTC));

        assertThat(other.isValid(HEADER, BODY)).isFalse();
    }

    /** Um webhook antigo capturado no caminho e reenviado depois. */
    @Test
    void rejectsAnOldSignature() {
        assertThat(verifierAt(SIGNED_AT + Duration.ofMinutes(6).toSeconds()).isValid(HEADER, BODY)).isFalse();
    }

    @Test
    void rejectsMalformedHeaders() {
        var verifier = verifierAt(SIGNED_AT);

        assertThat(verifier.isValid("", BODY)).isFalse();
        assertThat(verifier.isValid("t=1700000000", BODY)).isFalse();
        assertThat(verifier.isValid("v1=89e0", BODY)).isFalse();
        assertThat(verifier.isValid("t=abc,v1=89e0", BODY)).isFalse();
        assertThat(verifier.isValid("lixo", BODY)).isFalse();
    }

    @Test
    void signsLikeThePsp() {
        assertThat("t=" + SIGNED_AT + ",v1=" + WebhookSignatureVerifier.sign("segredo", SIGNED_AT, BODY))
                .isEqualTo(HEADER);
    }
}
