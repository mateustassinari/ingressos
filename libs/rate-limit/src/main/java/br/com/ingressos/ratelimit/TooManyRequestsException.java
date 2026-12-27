package br.com.ingressos.ratelimit;

import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Passou do limite. O Spring já a transforma em 429, com o cabeçalho {@code Retry-After}. */
public class TooManyRequestsException extends ErrorResponseException {

    private final long retryAfterSeconds;

    TooManyRequestsException(Duration retryAfter) {
        super(HttpStatus.TOO_MANY_REQUESTS, problem(seconds(retryAfter)), null);
        this.retryAfterSeconds = seconds(retryAfter);
    }

    @Override
    public HttpHeaders getHeaders() {
        var headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        return headers;
    }

    /** Para cima: quem espera o tempo pedido não pode ser recusado de novo por uma fração de segundo. */
    private static long seconds(Duration time) {
        return Math.max(1, Math.ceilDiv(time.toMillis(), 1_000L));
    }

    private static ProblemDetail problem(long seconds) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                "Espere " + seconds + (seconds == 1 ? " segundo" : " segundos") + " e tente de novo.");
        problem.setTitle("Muitas tentativas");
        return problem;
    }
}
