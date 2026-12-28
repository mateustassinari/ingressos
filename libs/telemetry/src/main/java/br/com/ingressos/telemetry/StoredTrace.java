package br.com.ingressos.telemetry;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * O rastro guardado junto de um trabalho que será feito depois, por outra thread ou outro serviço: um evento no outbox,
 * uma mensagem na fila, uma cobrança à espera do PSP. O formato é o do cabeçalho {@code traceparent} (W3C), com 55
 * caracteres.
 *
 * <p>Nunca atrapalha o trabalho: sem rastro, ou com um texto que não é um rastro, tudo segue como se ele não existisse.
 */
public final class StoredTrace {

    /** Nome do cabeçalho ou do atributo da mensagem que leva o rastro. */
    public static final String HEADER = "traceparent";

    private static final Pattern FORMAT = Pattern.compile("00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}");

    private StoredTrace() {
    }

    /** O rastro do que está acontecendo agora, para guardar. Nulo se não há nenhum. */
    public static @Nullable String current() {
        SpanContext now = Span.current().getSpanContext();
        if (!now.isValid()) {
            return null;
        }
        return "00-" + now.getTraceId() + "-" + now.getSpanId() + "-" + now.getTraceFlags().asHex();
    }

    /** Faz o trabalho na mesma linha do tempo: o que acontecer nele aparece no rastro guardado. */
    public static <T extends @Nullable Object> T resume(@Nullable String stored, Supplier<T> work) {
        SpanContext before = parse(stored);
        if (!before.isValid()) {
            return work.get();
        }
        try (var ignored = Span.wrap(before).makeCurrent()) {
            return work.get();
        }
    }

    /** Põe, no que está acontecendo agora, um link para o rastro guardado. Os dois continuam separados. */
    public static void link(@Nullable String stored) {
        SpanContext before = parse(stored);
        if (before.isValid()) {
            Span.current().addLink(before);
        }
    }

    private static SpanContext parse(@Nullable String stored) {
        if (stored == null || !FORMAT.matcher(stored).matches()) {
            return SpanContext.getInvalid();
        }
        return SpanContext.createFromRemoteParent(stored.substring(3, 35), stored.substring(36, 52),
                TraceFlags.fromHex(stored, 53), TraceState.getDefault());
    }
}
