package br.com.ingressos.telemetry;

import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;

/**
 * Clientes HTTP que aparecem no rastro. Todo cliente de um serviço sai daqui: quem o monta precisa dizer se do outro lado
 * está um serviço nosso ou uma empresa de fora.
 */
public final class TracedHttp {

    /** Os cabeçalhos que levam o rastro de um serviço para o outro (W3C Trace Context e Baggage). */
    static final List<String> TRACE_HEADERS = List.of("traceparent", "tracestate", "baggage");

    private static final ClientHttpRequestInterceptor WITHOUT_TRACE_HEADERS = (request, body, execution) -> {
        TRACE_HEADERS.forEach(request.getHeaders()::remove);
        return execution.execute(request, body);
    };

    private final ObservationRegistry observations;

    public TracedHttp(ObservationRegistry observations) {
        this.observations = observations;
    }

    /**
     * Para um serviço nosso: ele recebe o rastro e continua a mesma linha do tempo.
     *
     * @param name o nome do outro serviço, que aparece no rastro e nas métricas
     */
    public RestClient.Builder toOurService(String name) {
        return RestClient.builder().observationRegistry(observations)
                .observationConvention(new NamedPeerConvention(name));
    }

    /**
     * Para uma empresa de fora, como o PSP. A chamada aparece no nosso rastro (quando saiu, quanto demorou, o que
     * respondeu), mas o número dele não sai daqui: é informação interna.
     *
     * @param name o nome da empresa, que aparece no rastro e nas métricas
     */
    public RestClient.Builder toOutsider(String name) {
        return toOurService(name).requestInterceptor(WITHOUT_TRACE_HEADERS);
    }
}
