package br.com.ingressos.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SpanProcessor;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class StoredTraceTest {

    private static final String STORED = "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01";

    @Test
    void currentTraceIsStoredAndResumed() {
        inSpan(before -> {
            String stored = StoredTrace.current();
            assertThat(stored).hasSize(55);

            assertThat(StoredTrace.<@Nullable String>resume(STORED, StoredTrace::current)).isEqualTo(STORED);
            assertThat(StoredTrace.current()).isEqualTo(stored);
        });
    }

    @Test
    void thereIsNothingToStoreOutsideATrace() {
        assertThat(StoredTrace.current()).isNull();
    }

    /** O trabalho vale mais que o rastro: um texto estranho no banco ou na mensagem não pode impedi-lo. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "lixo", "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331",
        "00-00000000000000000000000000000000-0000000000000000-01"})
    void workIsDoneWithoutAValidTrace(@Nullable String stored) {
        assertThat(StoredTrace.resume(stored, () -> "feito")).isEqualTo("feito");
        inSpan(span -> {
            StoredTrace.link(stored);
            assertThat(((ReadableSpan) span).toSpanData().getLinks()).isEmpty();
        });
    }

    @Test
    void linkKeepsBothTracesApart() {
        inSpan(span -> {
            StoredTrace.link(STORED);

            var data = ((ReadableSpan) span).toSpanData();
            assertThat(data.getLinks()).singleElement()
                    .satisfies(link -> assertThat(link.getSpanContext().getSpanId()).isEqualTo("b7ad6b7169203331"));
            assertThat(data.getTraceId()).isNotEqualTo("0af7651916cd43dd8448eb211c80319c");
        });
    }

    @Test
    void tagsSayWhichOrderAndHold() {
        UUID order = UUID.randomUUID();
        UUID hold = UUID.randomUUID();
        inSpan(span -> {
            TraceTags.order(order);
            TraceTags.hold(hold);

            assertThat(((ReadableSpan) span).toSpanData().getAttributes().asMap().values())
                    .containsExactlyInAnyOrder(order.toString(), hold.toString());
        });
    }

    private static void inSpan(Consumer<Span> work) {
        try (var provider = SdkTracerProvider.builder().addSpanProcessor(new Listening()).build()) {
            Span span = provider.get("test").spanBuilder("trabalho").startSpan();
            try (var ignored = span.makeCurrent()) {
                work.accept(span);
            } finally {
                span.end();
            }
        }
    }

    /** Sem ninguém para receber os dados, o SDK nem cria as etapas. */
    private static final class Listening implements SpanProcessor {

        @Override
        public void onStart(Context parent, ReadWriteSpan span) {
        }

        @Override
        public boolean isStartRequired() {
            return true;
        }

        @Override
        public void onEnd(ReadableSpan span) {
        }

        @Override
        public boolean isEndRequired() {
            return false;
        }
    }
}
