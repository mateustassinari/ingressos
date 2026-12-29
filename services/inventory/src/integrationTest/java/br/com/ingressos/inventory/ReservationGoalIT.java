package br.com.ingressos.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.ingressos.inventory.application.StockService;
import br.com.ingressos.inventory.domain.EventDayId;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.distribution.CountAtBucket;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** A meta da reserva é responder em até 500 ms (ADR 16): sem essa faixa na medição, o alerta nunca dispararia. */
@InventoryIntegrationTest
class ReservationGoalIT {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private StockService stock;

    @Autowired
    private MeterRegistry registry;

    @Test
    void reservationTimeIsMeasuredAgainstTheGoal() {
        EventDayId eventDay = EventDayId.random();
        stock.register(StockFixtures.oneRow(eventDay, 10));

        new HoldApi(mvc).reserve(eventDay, UUID.randomUUID(), "[\"A1\"]");

        var timer = registry.get("http.server.request.duration")
                .tag("http.route", "/event-days/{eventDayId}/holds").tag("http.response.status_code", "201").timer();
        assertThat(Arrays.stream(timer.takeSnapshot().histogramCounts())
                .map((CountAtBucket range) -> range.bucket(TimeUnit.MILLISECONDS))).contains(500.0);
    }
}
