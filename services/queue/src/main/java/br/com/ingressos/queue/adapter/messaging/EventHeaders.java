package br.com.ingressos.queue.adapter.messaging;

import br.com.ingressos.outbox.OutboxHeaders;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;

/** Os cabeçalhos que o outbox põe em cada mensagem (ADR 12). */
record EventHeaders(UUID id, String type, String version) {

    static EventHeaders of(ConsumerRecord<String, String> record) {
        String id = text(record, OutboxHeaders.EVENT_ID);
        try {
            return new EventHeaders(UUID.fromString(id), text(record, OutboxHeaders.EVENT_TYPE),
                    text(record, OutboxHeaders.EVENT_VERSION));
        } catch (IllegalArgumentException e) {
            throw new MalformedEventException("Cabeçalho event-id inválido: " + id, e);
        }
    }

    void requireVersion(String supported) {
        if (!supported.equals(version)) {
            throw new MalformedEventException("Versão de " + type + " não suportada: " + version);
        }
    }

    private static String text(ConsumerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        if (header == null) {
            throw new MalformedEventException("Mensagem sem o cabeçalho " + name);
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
