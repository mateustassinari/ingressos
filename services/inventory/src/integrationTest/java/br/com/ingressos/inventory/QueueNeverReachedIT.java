package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** O Inventário subiu com a Fila fora do ar: sem chave, não reserva, mas pede para tentar de novo. */
@InventoryIntegrationTest
@TestPropertySource(properties = "test.queue.reachable=false")
class QueueNeverReachedIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    @Test
    void reservationWaitsForTheKeys() {
        EventDayId eventDay = EventDayId.random();
        stock.register(StockFixtures.oneRow(eventDay, 10));

        assertThat(new HoldApi(mvc).reserve(eventDay, UUID.randomUUID(), "[\"A1\"]"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
