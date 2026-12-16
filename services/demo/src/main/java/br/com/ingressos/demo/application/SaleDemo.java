package br.com.ingressos.demo.application;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutionException;
import java.util.random.RandomGenerator;

/**
 * As duas cenas da demonstração. Cada cena publica uma sessão nova pelo catálogo, espera o estoque chegar
 * aos Inventários pelo Redpanda e então compra. A página acompanha pelos mapas de assentos.
 *
 * <p>As cenas ficam só na memória: a demonstração não guarda nada, e a verdade está nos Inventários.
 */
public class SaleDemo {

    static final String SECTION = "Plateia";

    static final SessionSpec DUPLICATE_SEAT_SESSION = new SessionSpec("Abertura de venda: assento duplicado", SECTION,
            rows(), List.of(new SessionSpec.Tier("Lote 1", "140.00", null)));

    /** Lote 1 com 8 vagas e o resto no Lote 2. */
    static final SessionSpec TIER_SESSION = new SessionSpec("Abertura de venda: o lote não volta", SECTION, rows(),
            List.of(new SessionSpec.Tier("Lote 1", "140.00", 8), new SessionSpec.Tier("Lote 2", "180.00", null)));

    /** Na cena do lote: 5 compradores de 2 assentos. Os 4 primeiros esgotam o Lote 1; o quinto já paga o Lote 2. */
    static final int TIER_BUYERS = 5;

    private final Catalog catalog;
    private final Inventory correct;
    private final Inventory naive;
    private final ExecutorService executor;
    private final Settings settings;
    private final RandomGenerator random;
    private final Map<UUID, Scene> scenes = new ConcurrentHashMap<>();

    /**
     * Os números de cada cena.
     *
     * @param buyers quantos compradores clicam juntos na cena do assento duplicado
     * @param stockTimeout quanto esperar o estoque da sessão chegar aos Inventários
     * @param pollInterval de quanto em quanto tempo perguntar se o estoque chegou
     * @param gapBetweenBuyers pausa entre as reservas e entre os pagamentos da cena do lote, para a página mostrar a sequência
     */
    public record Settings(int buyers, Duration stockTimeout, Duration pollInterval, Duration gapBetweenBuyers) {
    }

    public SaleDemo(Catalog catalog, Inventory correct, Inventory naive, ExecutorService executor, Settings settings,
            RandomGenerator random) {
        this.catalog = catalog;
        this.correct = correct;
        this.naive = naive;
        this.executor = executor;
        this.settings = settings;
        this.random = random;
    }

    /** Começa a corrida nas duas instalações e volta logo; a corrida segue em segundo plano. */
    public Scene startDuplicateSeat() {
        UUID eventDay = catalog.publish(DUPLICATE_SEAT_SESSION);
        awaitStock(eventDay, List.of(correct, naive));
        var scene = new Scene(eventDay, Scene.Kind.DUPLICATE_SEAT, Scene.Status.RUNNING, Scene.Tally.EMPTY,
                Scene.Tally.EMPTY, null);
        scenes.put(eventDay, scene);
        List<List<String>> requests = buyerRequests();
        executor.execute(() -> {
            List<Scene.Tally> tallies = race(eventDay, requests);
            scenes.computeIfPresent(eventDay, (id, s) -> s.done(tallies.get(0), tallies.get(1), null));
        });
        return scene;
    }

    /**
     * Começa as compras em sequência na instalação correta e volta logo. Todos reservam, um depois do outro;
     * depois, todos pagam, menos o primeiro, que levou assentos do Lote 1. Só a reserva dele vence.
     */
    public Scene startTierDoesNotReturn() {
        UUID eventDay = catalog.publish(TIER_SESSION);
        awaitStock(eventDay, List.of(correct));
        var scene = new Scene(eventDay, Scene.Kind.TIER_DOES_NOT_RETURN, Scene.Status.RUNNING, Scene.Tally.EMPTY,
                Scene.Tally.EMPTY, null);
        scenes.put(eventDay, scene);
        executor.execute(() -> {
            Scene done = sellTiers(scene);
            scenes.put(eventDay, done);
        });
        return scene;
    }

    /** A sequência só faz sentido completa: na primeira recusa ou falha, a cena termina e a página avisa. */
    private Scene sellTiers(Scene scene) {
        List<String> seats = TIER_SESSION.seatLabels();
        var holds = new ArrayList<Inventory.Hold>();
        try {
            for (int buyer = 0; buyer < TIER_BUYERS; buyer++) {
                Optional<Inventory.Hold> hold = correct.reserve(scene.eventDayId(), SECTION,
                        seats.subList(buyer * 2, buyer * 2 + 2));
                if (hold.isEmpty()) {
                    return scene.done(new Scene.Tally(holds.size(), 1, 0), Scene.Tally.EMPTY, null);
                }
                holds.add(hold.get());
                pause(settings.gapBetweenBuyers());
            }
            for (Inventory.Hold hold : holds.subList(1, holds.size())) {
                correct.pay(hold);
                pause(settings.gapBetweenBuyers());
            }
        } catch (RuntimeException e) {
            return scene.done(new Scene.Tally(holds.size(), 0, 1), Scene.Tally.EMPTY, null);
        }
        return scene.done(new Scene.Tally(holds.size(), 0, 0), Scene.Tally.EMPTY, holds.getFirst().expiresAt());
    }

    public Scene find(UUID eventDay) {
        Scene scene = scenes.get(eventDay);
        if (scene == null) {
            throw new SceneNotFoundException(eventDay);
        }
        return scene;
    }

    /** O mapa de assentos de uma das instalações. {@code naive} escolhe a ingênua. */
    public Optional<String> seatMap(UUID eventDay, boolean naive) {
        find(eventDay);
        return (naive ? this.naive : correct).seatMap(eventDay);
    }

    /** Cada comprador pede de 1 a 3 assentos sorteados; os mesmos pedidos vão às duas instalações. */
    private List<List<String>> buyerRequests() {
        List<String> seats = DUPLICATE_SEAT_SESSION.seatLabels();
        var requests = new ArrayList<List<String>>();
        for (int i = 0; i < settings.buyers(); i++) {
            var shuffled = new ArrayList<>(seats);
            Collections.shuffle(shuffled, Random.from(random));
            requests.add(List.copyOf(shuffled.subList(0, 1 + random.nextInt(3))));
        }
        return requests;
    }

    /**
     * Todos os compradores das duas instalações esperam na mesma barreira e saem juntos: as duas recebem
     * os mesmos pedidos no mesmo instante. Devolve o placar da correta e o da ingênua.
     */
    private List<Scene.Tally> race(UUID eventDay, List<List<String>> requests) {
        var gate = new CyclicBarrier(requests.size() * 2);
        var correctCalls = new ArrayList<Future<Outcome>>();
        var naiveCalls = new ArrayList<Future<Outcome>>();
        for (List<String> seats : requests) {
            correctCalls.add(executor.submit(() -> attempt(gate, correct, eventDay, seats)));
            naiveCalls.add(executor.submit(() -> attempt(gate, naive, eventDay, seats)));
        }
        return List.of(tally(correctCalls), tally(naiveCalls));
    }

    private enum Outcome { ACCEPTED, REJECTED, FAILED }

    private static Outcome attempt(CyclicBarrier gate, Inventory inventory, UUID eventDay, List<String> seats) {
        try {
            gate.await();
            return inventory.reserve(eventDay, SECTION, seats).isPresent() ? Outcome.ACCEPTED : Outcome.REJECTED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Outcome.FAILED;
        } catch (BrokenBarrierException | RuntimeException e) {
            return Outcome.FAILED;
        }
    }

    private static Scene.Tally tally(List<Future<Outcome>> calls) {
        int accepted = 0;
        int rejected = 0;
        int failed = 0;
        for (Future<Outcome> call : calls) {
            Outcome outcome;
            try {
                outcome = call.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                outcome = Outcome.FAILED;
            } catch (ExecutionException e) {
                outcome = Outcome.FAILED;
            }
            switch (outcome) {
                case ACCEPTED -> accepted++;
                case REJECTED -> rejected++;
                case FAILED -> failed++;
            }
        }
        return new Scene.Tally(accepted, rejected, failed);
    }

    /** O estoque chega pelo Redpanda, alguns instantes depois da publicação. */
    private void awaitStock(UUID eventDay, List<Inventory> inventories) {
        long attempts = Math.max(1, settings.stockTimeout().toMillis() / Math.max(1, settings.pollInterval().toMillis()));
        for (long i = 0; i < attempts; i++) {
            if (inventories.stream().allMatch(inventory -> inventory.seatMap(eventDay).isPresent())) {
                return;
            }
            pause(settings.pollInterval());
        }
        throw new SceneFailedException("O estoque da sessão não chegou aos Inventários em "
                + settings.stockTimeout().toSeconds() + " s. As duas instalações do Inventário estão rodando?");
    }

    /** Três fileiras de 8: 24 assentos, poucos o bastante para a disputa ser visível no mapa. */
    private static List<SessionSpec.Row> rows() {
        return List.of(new SessionSpec.Row("A", 8), new SessionSpec.Row("B", 8), new SessionSpec.Row("C", 8));
    }

    private static void pause(Duration duration) {
        if (duration.isZero()) {
            return;
        }
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SceneFailedException("Cena interrompida", e);
        }
    }
}
