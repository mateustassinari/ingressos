package br.com.ingressos.telemetry;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import org.jspecify.annotations.Nullable;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention;

/** Dá à chamada um nome que diz para quem ela é, como {@code psp POST /charges}, em vez de só {@code http post}. */
final class NamedPeerConvention extends DefaultClientRequestObservationConvention {

    private final String peer;

    NamedPeerConvention(String peer) {
        this.peer = peer;
    }

    @Override
    public String getContextualName(ClientRequestObservationContext context) {
        var request = context.getCarrier();
        String method = request == null ? "" : " " + request.getMethod().name();
        // O modelo do endereço, com {id}: o nome não pode mudar a cada pedido.
        return peer + method + path(context.getUriTemplate());
    }

    @Override
    public KeyValues getLowCardinalityKeyValues(ClientRequestObservationContext context) {
        return super.getLowCardinalityKeyValues(context).and(KeyValue.of("peer.service", peer));
    }

    private static String path(@Nullable String template) {
        if (template == null) {
            return "";
        }
        int scheme = template.indexOf("://");
        int start = template.indexOf('/', scheme < 0 ? 0 : scheme + 3);
        return start < 0 ? "" : " " + template.substring(start);
    }
}
