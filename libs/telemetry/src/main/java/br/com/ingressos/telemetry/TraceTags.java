package br.com.ingressos.telemetry;

import io.opentelemetry.api.trace.Span;
import java.util.UUID;

/**
 * Os números que ajudam a achar um rastro: com o id do pedido, aparecem todas as etapas dele. Só ids nossos, nunca um
 * dado da pessoa (ADR 15). Vão para o rastro, e não para as métricas, onde cada valor criaria uma série nova.
 */
public final class TraceTags {

    static final String ORDER_ID = "ingressos.order.id";
    static final String HOLD_ID = "ingressos.hold.id";

    private TraceTags() {
    }

    public static void order(UUID id) {
        Span.current().setAttribute(ORDER_ID, id.toString());
    }

    public static void hold(UUID id) {
        Span.current().setAttribute(HOLD_ID, id.toString());
    }
}
