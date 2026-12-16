package br.com.ingressos.demo.adapter.web;

import br.com.ingressos.demo.application.SaleDemo;
import br.com.ingressos.demo.application.Scene;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A API que a página usa: começa uma cena, acompanha e lê os mapas de assentos dos Inventários. */
@RestController
@RequestMapping("/api/scenes")
class SceneController {

    private final SaleDemo demo;

    SceneController(SaleDemo demo) {
        this.demo = demo;
    }

    @PostMapping("/duplicate-seat")
    ResponseEntity<Scene> duplicateSeat() {
        return ResponseEntity.status(HttpStatus.CREATED).body(demo.startDuplicateSeat());
    }

    @PostMapping("/tier-does-not-return")
    ResponseEntity<Scene> tierDoesNotReturn() {
        return ResponseEntity.status(HttpStatus.CREATED).body(demo.startTierDoesNotReturn());
    }

    @GetMapping("/{eventDayId}")
    Scene scene(@PathVariable UUID eventDayId) {
        return demo.find(eventDayId);
    }

    /** {@code installation}: {@code correct} ou {@code naive}. O JSON vem como o Inventário devolveu. */
    @GetMapping("/{eventDayId}/seat-maps/{installation}")
    ResponseEntity<String> seatMap(@PathVariable UUID eventDayId, @PathVariable String installation) {
        if (!installation.equals("correct") && !installation.equals("naive")) {
            return ResponseEntity.notFound().build();
        }
        return demo.seatMap(eventDayId, installation.equals("naive"))
                .map(map -> ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(map))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
