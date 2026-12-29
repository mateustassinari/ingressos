package br.com.ingressos.principal.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.principal.PrincipalIntegrationTest;
import br.com.ingressos.principal.StubPspClient;
import br.com.ingressos.principal.checkout.adapter.persistence.OrderGoal;
import br.com.ingressos.principal.checkout.api.PaymentResults;
import br.com.ingressos.principal.checkout.application.CheckoutService;
import br.com.ingressos.principal.checkout.domain.BuyerId;
import br.com.ingressos.principal.payment.domain.PspPaymentStatus;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A meta da compra (ADR 16): o pedido sem resultado conta como atrasado assim que passa de 1 minuto, e cada pedido conta
 * uma vez só.
 */
@PrincipalIntegrationTest
class OrderGoalIT {

    @Autowired
    private CheckoutService checkout;

    @Autowired
    private PaymentResults paymentResults;

    @Autowired
    private OrderGoal goal;

    @Autowired
    private StubPspClient psp;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MeterRegistry registry;

    private double onTime;
    private double late;

    @BeforeEach
    void countWhatOtherTestsLeft() {
        goal.countOverdue();
        onTime = counted("ON_TIME");
        late = counted("LATE");
    }

    @AfterEach
    void approveAgain() {
        psp.respondWith(PspPaymentStatus.APPROVED);
    }

    @Test
    void orderWithAResultInTimeMeetsTheGoal() {
        place();

        assertCounted(1, 0);
    }

    /** Com o PSP fora do ar, o pedido não termina: a falha aparece mesmo assim. */
    @Test
    void orderWithoutAResultIsLateOnlyOnce() {
        UUID order = placeAndWaitForThePsp();
        goal.countOverdue();
        assertCounted(0, 0);

        age(order);
        goal.countOverdue();
        goal.countOverdue();
        assertCounted(0, 1);

        paymentResults.paymentApproved(order);
        assertCounted(0, 1);
    }

    /** O resultado chegou depois do prazo e antes da contagem. */
    @Test
    void lateResultIsCountedWhenItArrives() {
        UUID order = placeAndWaitForThePsp();
        age(order);

        paymentResults.paymentApproved(order);
        goal.countOverdue();

        assertCounted(0, 1);
    }

    private UUID placeAndWaitForThePsp() {
        psp.respondWith(PspPaymentStatus.PENDING);
        return place();
    }

    private UUID place() {
        return checkout.place(new BuyerId(UUID.randomUUID()), UUID.randomUUID(), "key-1").order().id().value();
    }

    private void age(UUID order) {
        jdbc.sql("UPDATE checkout.orders SET created_at = created_at - INTERVAL '61 seconds' WHERE id = :id")
                .param("id", order).update();
    }

    private void assertCounted(int expectedOnTime, int expectedLate) {
        assertThat(counted("ON_TIME") - onTime).as("no prazo").isEqualTo(expectedOnTime);
        assertThat(counted("LATE") - late).as("atrasados").isEqualTo(expectedLate);
    }

    private double counted(String result) {
        return registry.get("ingressos.orders.goal").tag("result", result).counter().count();
    }
}
