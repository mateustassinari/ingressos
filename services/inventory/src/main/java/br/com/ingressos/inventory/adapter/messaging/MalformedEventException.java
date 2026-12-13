package br.com.ingressos.inventory.adapter.messaging;

/**
 * Mensagem que não dá para ler: cabeçalho faltando, versão desconhecida ou JSON fora do contrato.
 * Tentar de novo não adianta; vai direto para a DLQ.
 */
public class MalformedEventException extends RuntimeException {

    MalformedEventException(String message, Throwable cause) {
        super(message, cause);
    }

    MalformedEventException(String message) {
        super(message);
    }
}
