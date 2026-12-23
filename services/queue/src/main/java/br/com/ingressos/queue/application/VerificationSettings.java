package br.com.ingressos.queue.application;

import java.time.Duration;

/**
 * Prazos da verificação humana.
 *
 * @param tokenValidity quanto o fornecedor aceita um token
 * @param abandonedAfter depois disso, uma verificação sem resposta é dada como perdida
 */
public record VerificationSettings(Duration tokenValidity, Duration abandonedAfter) {
}
