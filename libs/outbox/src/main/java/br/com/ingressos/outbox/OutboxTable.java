package br.com.ingressos.outbox;

import java.util.regex.Pattern;

/**
 * Nome de uma tabela do outbox ou de mensagens processadas, como {@code messaging.outbox}.
 * Validado porque entra no SQL como texto: só letras minúsculas, números, {@code _} e um ponto.
 */
record OutboxTable(String name) {

    private static final Pattern IDENTIFIER = Pattern.compile("[a-z_][a-z0-9_]*(\\.[a-z_][a-z0-9_]*)?");

    OutboxTable {
        if (!IDENTIFIER.matcher(name).matches()) {
            throw new IllegalArgumentException("Nome de tabela inválido: " + name);
        }
    }

    @Override
    public String toString() {
        return name;
    }
}
