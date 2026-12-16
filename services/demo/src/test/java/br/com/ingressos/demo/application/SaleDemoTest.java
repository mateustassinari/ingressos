package br.com.ingressos.demo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** As cenas, com o catálogo e os Inventários trocados por versões em memória. */
class SaleDemoTest {

    private static final UUID EVENT_DAY = UUID.randomUUID();
    private static final Instant EXPIRY = Instant.parse("2026-12-15T12:00:20Z");

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final RecordingCatalog catalog = new RecordingCatalog();
    private final FakeInventory correct = new FakeInventory();
    private final FakeInventory naive = new FakeInventory();

    @AfterEach
    void stop() {
        executor.close();
    }

    private SaleDemo demo(int buyers) {
        return new SaleDemo(catalog, correct, naive, executor,
                new SaleDemo.Settings(buyers, Duration.ofMillis(200), Duration.ofMillis(10), Duration.ZERO),
                new SplittableRandom(7));
    }

    @Test
    void duplicateSeatSendsTheSameRequestsToBothInstallations() {
        SaleDemo demo = demo(50);

        Scene started = demo.startDuplicateSeat();

        assertThat(started.status()).isEqualTo(Scene.Status.RUNNING);
        assertThat(catalog.published).containsExactly(SaleDemo.DUPLICATE_SEAT_SESSION);
        await().atMost(Duration.ofSeconds(5)).until(() -> demo.find(EVENT_DAY).status() == Scene.Status.DONE);
        Scene done = demo.find(EVENT_DAY);
        assertThat(done.correct().accepted() + done.correct().rejected()).isEqualTo(50);
        assertThat(done.naive().accepted() + done.naive().rejected()).isEqualTo(50);
        assertThat(correct.requests).hasSize(50);
        assertThat(sorted(correct.requests)).isEqualTo(sorted(naive.requests));
        assertThat(correct.requests).allSatisfy(seats -> assertThat(seats).hasSizeBetween(1, 3).doesNotHaveDuplicates());
    }

    @Test
    void tierSceneBuysTwoSeatsPerBuyerInOrderOnTheCorrectInstallation() {
        SaleDemo demo = demo(0);

        demo.startTierDoesNotReturn();

        await().atMost(Duration.ofSeconds(5)).until(() -> demo.find(EVENT_DAY).status() == Scene.Status.DONE);
        assertThat(catalog.published).containsExactly(SaleDemo.TIER_SESSION);
        assertThat(correct.requests).containsExactly(List.of("A1", "A2"), List.of("A3", "A4"), List.of("A5", "A6"),
                List.of("A7", "A8"), List.of("B1", "B2"));
        assertThat(naive.requests).isEmpty();
        assertThat(demo.find(EVENT_DAY).correct()).isEqualTo(new Scene.Tally(5, 0, 0));
        assertThat(demo.find(EVENT_DAY).holdsExpireAt()).isEqualTo(EXPIRY);
    }

    @Test
    void everyoneButTheFirstBuyerPaysInTheTierScene() {
        SaleDemo demo = demo(0);

        demo.startTierDoesNotReturn();

        await().atMost(Duration.ofSeconds(5)).until(() -> demo.find(EVENT_DAY).status() == Scene.Status.DONE);
        assertThat(correct.holds).hasSize(5);
        assertThat(correct.paid).isEqualTo(correct.holds.subList(1, 5));
    }

    @Test
    void tierSceneEndsWithAFailureWhenAPaymentFails() {
        correct.paymentsWork = false;
        SaleDemo demo = demo(0);

        demo.startTierDoesNotReturn();

        await().atMost(Duration.ofSeconds(5)).until(() -> demo.find(EVENT_DAY).status() == Scene.Status.DONE);
        assertThat(demo.find(EVENT_DAY).correct()).isEqualTo(new Scene.Tally(5, 0, 1));
        assertThat(demo.find(EVENT_DAY).holdsExpireAt()).isNull();
    }

    @Test
    void sceneDoesNotStartWhenTheStockNeverArrives() {
        naive.stockArrived = false;
        SaleDemo demo = demo(1);

        assertThatThrownBy(demo::startDuplicateSeat)
                .isInstanceOf(SceneFailedException.class)
                .hasMessageContaining("não chegou aos Inventários");
        assertThat(correct.requests).isEmpty();
    }

    @Test
    void unknownSceneIsNotFound() {
        assertThatThrownBy(() -> demo(1).find(UUID.randomUUID())).isInstanceOf(SceneNotFoundException.class);
    }

    private static List<String> sorted(List<List<String>> requests) {
        var all = new ArrayList<String>();
        requests.forEach(seats -> all.add(String.join(",", seats)));
        Collections.sort(all);
        return all;
    }

    private static final class RecordingCatalog implements Catalog {

        final List<SessionSpec> published = new ArrayList<>();

        @Override
        public UUID publish(SessionSpec spec) {
            published.add(spec);
            return EVENT_DAY;
        }
    }

    /** Aceita o pedido se nenhum dos assentos foi pedido antes. */
    private static final class FakeInventory implements Inventory {

        final List<List<String>> requests = Collections.synchronizedList(new ArrayList<>());
        private final Set<String> taken = new HashSet<>();
        volatile boolean stockArrived = true;

        final List<Hold> holds = Collections.synchronizedList(new ArrayList<>());
        final List<Hold> paid = Collections.synchronizedList(new ArrayList<>());
        volatile boolean paymentsWork = true;

        @Override
        public synchronized Optional<Hold> reserve(UUID eventDayId, String section, List<String> seats) {
            requests.add(seats);
            boolean free = seats.stream().noneMatch(taken::contains);
            taken.addAll(seats);
            if (!free) {
                return Optional.empty();
            }
            var hold = new Hold(UUID.randomUUID(), UUID.randomUUID(), EXPIRY);
            holds.add(hold);
            return Optional.of(hold);
        }

        @Override
        public void pay(Hold hold) {
            if (!paymentsWork) {
                throw new IllegalStateException("pagamento fora do ar");
            }
            paid.add(hold);
        }

        @Override
        public Optional<String> seatMap(UUID eventDayId) {
            return stockArrived ? Optional.of("{}") : Optional.empty();
        }
    }
}
