package br.com.ingressos.notification.adapter.sqs

import java.time.Duration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RetryDelayTest {

    private val base = Duration.ofSeconds(5)

    @Test
    fun doublesAtEachAttempt() {
        assertThat(EmailQueueWorker.retryDelay(base, 1)).isEqualTo(Duration.ofSeconds(5))
        assertThat(EmailQueueWorker.retryDelay(base, 2)).isEqualTo(Duration.ofSeconds(10))
        assertThat(EmailQueueWorker.retryDelay(base, 3)).isEqualTo(Duration.ofSeconds(20))
    }

    /** O SQS não aceita esconder a mensagem por mais de 12 horas. */
    @Test
    fun neverExceedsTwelveHours() {
        assertThat(EmailQueueWorker.retryDelay(base, 40)).isEqualTo(Duration.ofHours(12))
    }

    @Test
    fun zeroBaseRetriesRightAway() {
        assertThat(EmailQueueWorker.retryDelay(Duration.ZERO, 3)).isEqualTo(Duration.ZERO)
    }
}
