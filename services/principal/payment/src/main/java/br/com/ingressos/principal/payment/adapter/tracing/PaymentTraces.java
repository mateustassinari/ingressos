package br.com.ingressos.principal.payment.adapter.tracing;

import br.com.ingressos.principal.payment.application.PendingCheckTrace;
import br.com.ingressos.telemetry.StoredTrace;
import br.com.ingressos.telemetry.TraceTags;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Liga a decisão do PSP, venha do aviso ou da consulta de segurança, ao pedido que criou a cobrança (ADR 15). São dois rastros com um link, e não um só: o PSP pode
 * levar horas para decidir, e uma barra de horas esconderia as etapas curtas.
 */
@Component
public class PaymentTraces implements PendingCheckTrace {

    private final JdbcClient jdbc;
    private final ObservationRegistry observations;

    PaymentTraces(JdbcClient jdbc, ObservationRegistry observations) {
        this.jdbc = jdbc;
        this.observations = observations;
    }

    /** A consulta não nasce de um pedido HTTP: sem isto, cada chamada dela seria um rastro solto. */
    @Override
    public boolean follow(String paymentId, BooleanSupplier check) {
        Observation observation = Observation.createNotStarted("payment.check", observations);
        return Boolean.TRUE.equals(observation.observe(() -> {
            linkToOrder(paymentId);
            return check.getAsBoolean();
        }));
    }

    public void linkToOrder(String paymentId) {
        jdbc.sql("SELECT order_id, trace_parent FROM payment.psp_payment WHERE payment_id = :id")
                .param("id", paymentId)
                .query((rs, n) -> new Origin(rs.getObject("order_id", UUID.class), rs.getString("trace_parent")))
                .optional()
                .ifPresent(origin -> {
                    TraceTags.order(origin.orderId());
                    StoredTrace.link(origin.trace());
                });
    }

    private record Origin(UUID orderId, @Nullable String trace) {
    }
}
