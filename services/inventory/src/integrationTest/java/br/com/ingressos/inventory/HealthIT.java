package br.com.ingressos.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@InventoryIntegrationTest
class HealthIT {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @ValueSource(strings = {"liveness", "readiness"})
    void loadBalancerSeesWhetherTheServiceIsUp(String probe) throws Exception {
        mvc.perform(get("/actuator/health/" + probe))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT));
    }

    /** Sem Spring Security aqui: o que não é exposto não existe. */
    @ParameterizedTest
    @ValueSource(strings = {"/actuator/env", "/actuator/metrics", "/actuator/beans", "/actuator/heapdump"})
    void everythingElseDoesNotExist(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isNotFound());
    }
}
