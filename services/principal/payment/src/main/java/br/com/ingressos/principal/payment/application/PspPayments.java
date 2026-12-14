package br.com.ingressos.principal.payment.application;

import br.com.ingressos.principal.payment.domain.PspPayment;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Porta: as cobranças feitas no PSP. */
public interface PspPayments {

    /** Grava a cobrança, se ainda não existe (a mesma cobrança volta quando a chamada é repetida). */
    void saveIfAbsent(PspPayment payment);

    Optional<PspPayment> find(String paymentId);

    void updateStatus(String paymentId, PspPaymentStatus status, Instant now);

    /** Cobranças pendentes criadas antes de {@code cutoff}: candidatas à consulta de segurança. */
    List<PspPayment> findPendingCreatedBefore(Instant cutoff, int limit);
}
