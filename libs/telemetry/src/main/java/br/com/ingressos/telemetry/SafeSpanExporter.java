package br.com.ingressos.telemetry;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.AttributeType;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.DelegatingSpanData;
import io.opentelemetry.sdk.trace.data.EventData;
import io.opentelemetry.sdk.trace.data.ExceptionEventData;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.data.StatusData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.util.Collection;
import java.util.List;

/** A porta de saída dos rastros: tira a mensagem dos erros e mascara o resto antes de enviar (ADR 15). */
final class SafeSpanExporter implements SpanExporter {

    private static final AttributeKey<String> EXCEPTION_TYPE = AttributeKey.stringKey("exception.type");
    private static final AttributeKey<String> EXCEPTION_STACKTRACE = AttributeKey.stringKey("exception.stacktrace");

    private final SpanExporter destination;

    SafeSpanExporter(SpanExporter destination) {
        this.destination = destination;
    }

    @Override
    public CompletableResultCode export(Collection<SpanData> spans) {
        List<SpanData> safe = spans.stream().<SpanData>map(SafeSpan::new).toList();
        return destination.export(safe);
    }

    @Override
    public CompletableResultCode flush() {
        return destination.flush();
    }

    @Override
    public CompletableResultCode shutdown() {
        return destination.shutdown();
    }

    private static Attributes masked(Attributes attributes) {
        var safe = attributes.toBuilder();
        attributes.forEach((key, value) -> {
            if (key.getType() == AttributeType.STRING) {
                safe.put(key.getKey(), SafeText.mask((String) value));
            }
        });
        return safe.build();
    }

    private static final class SafeSpan extends DelegatingSpanData {

        private final Attributes attributes;
        private final List<EventData> events;
        private final StatusData status;

        SafeSpan(SpanData span) {
            super(span);
            this.attributes = masked(span.getAttributes());
            this.events = span.getEvents().stream().map(SafeSpan::safe).toList();
            // A descrição do erro é a mensagem da exceção.
            this.status = StatusData.create(span.getStatus().getStatusCode(), "");
        }

        private static EventData safe(EventData event) {
            if (event instanceof ExceptionEventData failure) {
                Throwable error = failure.getException();
                return EventData.create(event.getEpochNanos(), event.getName(), Attributes.of(
                        EXCEPTION_TYPE, error.getClass().getName(),
                        EXCEPTION_STACKTRACE, SafeText.stackTrace(error)));
            }
            return EventData.create(event.getEpochNanos(), event.getName(), masked(event.getAttributes()));
        }

        @Override
        public Attributes getAttributes() {
            return attributes;
        }

        @Override
        public List<EventData> getEvents() {
            return events;
        }

        @Override
        public StatusData getStatus() {
            return status;
        }
    }
}
