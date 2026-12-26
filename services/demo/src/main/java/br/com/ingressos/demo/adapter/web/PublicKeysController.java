package br.com.ingressos.demo.adapter.web;

import br.com.ingressos.demo.adapter.http.SimulatedQueue;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** A chave pública com que o Inventário do perfil {@code demo} confere os tokens dos compradores simulados. */
@RestController
class PublicKeysController {

    private final SimulatedQueue queue;

    PublicKeysController(SimulatedQueue queue) {
        this.queue = queue;
    }

    @GetMapping("/.well-known/queue-keys.json")
    Map<String, Object> publicKeys() {
        return queue.publicKeys().toJSONObject(true);
    }
}
