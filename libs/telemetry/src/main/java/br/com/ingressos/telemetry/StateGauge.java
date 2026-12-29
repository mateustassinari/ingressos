package br.com.ingressos.telemetry;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Quantos há agora em cada estado, como assentos livres e vendidos. O valor vem do banco, de tempos em tempos: somar e
 * subtrair na memória erraria a cada vez que o serviço reinicia.
 *
 * <p>Com mais de uma instância, todas informam o mesmo número, porque leem o mesmo banco: na tela, use o maior, e não a
 * soma.
 */
public final class StateGauge {

    private final Map<String, Double> current = new ConcurrentHashMap<>();
    private final List<String> states;

    public StateGauge(MeterRegistry registry, String name, List<String> states) {
        this.states = List.copyOf(states);
        for (String state : states) {
            current.put(state, Double.NaN);
            Gauge.builder(name, current, values -> values.getOrDefault(state, Double.NaN)).tag("state", state)
                    .strongReference(true).register(registry);
        }
    }

    /**
     * Lê os números de novo. Um estado que não veio está vazio. Se a leitura falha, nenhum valor é informado: melhor um
     * buraco no gráfico do que um número velho.
     */
    public void refresh(Supplier<Map<String, Long>> query) {
        Map<String, Long> read;
        try {
            read = query.get();
        } catch (RuntimeException e) {
            states.forEach(state -> current.put(state, Double.NaN));
            throw e;
        }
        states.forEach(state -> current.put(state, read.getOrDefault(state, 0L).doubleValue()));
    }
}
