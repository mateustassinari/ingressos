package br.com.ingressos.architecture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.architecture.fixtures.clock.config.ClockConfig;
import br.com.ingressos.architecture.fixtures.clock.domain.HoldWithSystemClock;
import br.com.ingressos.architecture.fixtures.domainok.domain.Seat;
import br.com.ingressos.architecture.fixtures.domainspring.domain.SeatWithSpring;
import br.com.ingressos.architecture.fixtures.layers.application.ReserveSeats;
import br.com.ingressos.architecture.fixtures.modules.catalog.domain.UsesCheckoutApi;
import br.com.ingressos.architecture.fixtures.modules.catalog.domain.UsesCheckoutInternals;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/** Prova que cada regra pega a violação que promete pegar, e deixa passar o que é permitido. */
class ArchitectureRulesTest {

    private static final String MODULES_ROOT = "br.com.ingressos.architecture.fixtures.modules";

    @Test
    void dominioEmJavaPuroPassa() {
        assertPasses(ArchitectureRules.DOMAIN_IS_PLAIN_JAVA, Seat.class);
    }

    @Test
    void dominioComSpringFalha() {
        assertFails(ArchitectureRules.DOMAIN_IS_PLAIN_JAVA, "org.springframework", SeatWithSpring.class);
    }

    @Test
    void aplicacaoUsandoAdaptadorFalha() {
        assertFails(ArchitectureRules.APPLICATION_DOES_NOT_KNOW_ADAPTERS, "SeatRepositoryJdbc", ReserveSeats.class);
    }

    @Test
    void relogioInjetadoPassa() {
        assertPasses(ArchitectureRules.TIME_COMES_FROM_INJECTED_CLOCK, Seat.class);
    }

    @Test
    void relogioDoSistemaForaDaConfiguracaoFalha() {
        assertFails(ArchitectureRules.TIME_COMES_FROM_INJECTED_CLOCK, "Instant.now()", HoldWithSystemClock.class);
    }

    @Test
    void relogioDoSistemaNaConfiguracaoPassa() {
        assertPasses(ArchitectureRules.TIME_COMES_FROM_INJECTED_CLOCK, ClockConfig.class);
    }

    @Test
    void moduloUsandoApiDeOutroPassa() {
        assertPasses(ArchitectureRules.modulesTalkOnlyThroughApi(MODULES_ROOT), UsesCheckoutApi.class);
    }

    @Test
    void moduloUsandoInteriorDeOutroFalha() {
        assertFails(ArchitectureRules.modulesTalkOnlyThroughApi(MODULES_ROOT), "checkout.domain.Order",
                UsesCheckoutInternals.class);
    }

    private static void assertPasses(ArchRule rule, Class<?>... classes) {
        assertThatCode(() -> rule.check(importClasses(classes))).doesNotThrowAnyException();
    }

    private static void assertFails(ArchRule rule, String expectedInMessage, Class<?>... classes) {
        assertThatThrownBy(() -> rule.check(importClasses(classes)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(expectedInMessage);
    }

    private static JavaClasses importClasses(Class<?>... classes) {
        return new ClassFileImporter().importClasses(classes);
    }
}
