package br.com.ingressos.principal.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.PrincipalIntegrationTest;
import br.com.ingressos.principal.checkout.application.CheckoutEventPublisher;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.checkout.domain.CheckoutDomainEvent;
import br.com.ingressos.principal.checkout.domain.OrderId;
import br.com.ingressos.principal.checkout.domain.OrderPaid;
import br.com.ingressos.principal.checkout.domain.RefundIssued;
import br.com.ingressos.shared.Money;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Os eventos do Checkout saem no formato dos arquivos de contrato (libs/testing), que a Notificação
 * também confere do lado dela.
 */
@PrincipalIntegrationTest
class CheckoutEventsOutboxIT {

    private static final OrderId ORDER = new OrderId(UUID.fromString("5d2f8a10-3b4c-4d5e-8f60-718293a4b5c6"));
    private static final BuyerId BUYER = new BuyerId(UUID.fromString("0e1f2a3b-4c5d-4e6f-8a7b-8c9d0e1f2a3b"));
    private static final UUID HOLD = UUID.fromString("9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d");

    @Autowired
    private CheckoutEventPublisher publisher;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JsonMapper json;

    @Test
    void orderPaidMatchesTheContract() throws IOException {
        assertMatchesContract(new OrderPaid(ORDER, BUYER, HOLD, Money.of("600"), "pay_7f3e2d1c"),
                "OrderPaid", "/contracts/order-paid.v1.json");
    }

    @Test
    void refundIssuedMatchesTheContract() throws IOException {
        assertMatchesContract(new RefundIssued(ORDER, BUYER, "pay_7f3e2d1c", Money.of("600")),
                "RefundIssued", "/contracts/refund-issued.v1.json");
    }

    private void assertMatchesContract(CheckoutDomainEvent event, String type, String contractFile)
            throws IOException {
        transactions.executeWithoutResult(status -> publisher.publish(event));

        OutboxRow row = jdbc.sql("""
                SELECT topic, event_type, event_version, payload FROM messaging.outbox
                WHERE message_key = :key AND event_type = :type ORDER BY position DESC LIMIT 1
                """)
                .param("key", ORDER.value().toString())
                .param("type", type)
                .query((rs, n) -> new OutboxRow(rs.getString("topic"), rs.getInt("event_version"),
                        rs.getString("payload")))
                .single();
        assertThat(row.topic()).isEqualTo("checkout.events");
        assertThat(row.eventVersion()).isEqualTo(1);
        try (InputStream contract = getClass().getResourceAsStream(contractFile)) {
            assertThat(contract).as("arquivo de contrato em libs/testing").isNotNull();
            assertThat(json.readTree(row.payload())).isEqualTo(json.readTree(contract));
        }
    }

    private record OutboxRow(String topic, int eventVersion, String payload) {
    }
}
