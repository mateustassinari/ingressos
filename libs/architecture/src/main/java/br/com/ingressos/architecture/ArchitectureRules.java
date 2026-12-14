package br.com.ingressos.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import org.jspecify.annotations.Nullable;

/**
 * Regras que todo serviço dos ingressos cumpre. Cada serviço as roda com:
 *
 * <pre>
 * &#64;AnalyzeClasses(packages = "br.com.ingressos.inventory", importOptions = ImportOption.DoNotIncludeTests.class)
 * class ArchitectureTest {
 *     &#64;ArchTest static final ArchTests rules = ArchTests.in(ArchitectureRules.class);
 * }
 * </pre>
 *
 * <p>Convenção de pacotes (arquitetura hexagonal), dentro de cada serviço ou módulo:
 *
 * <ul>
 *   <li>{@code domain}: modelo e regras de negócio, em Java puro;
 *   <li>{@code application}: casos de uso e portas;
 *   <li>{@code adapter}: a borda (web, banco, mensageria, PSP);
 *   <li>{@code config}: a montagem com Spring;
 *   <li>{@code api}: num módulo do principal, o que os outros módulos podem usar dele.
 * </ul>
 *
 * <p>Regras com {@code allowEmptyShould(true)} passam enquanto o pacote ainda não existe.
 */
public final class ArchitectureRules {

    /** Raiz dos módulos do monolito modular (catálogo, checkout, pagamento...). */
    public static final String PRINCIPAL_ROOT = "br.com.ingressos.principal";

    /** Tipos de valor compartilhados (Money, ids): Java puro, liberados para o domínio. */
    public static final String SHARED = "br.com.ingressos.shared..";

    private ArchitectureRules() {
    }

    /**
     * O domínio é Java puro: não conhece Spring, JPA, Kafka nem as camadas de fora.
     * Pode usar a lib shared, que também é Java puro. No serviço em Kotlin, a biblioteca padrão do
     * Kotlin e as anotações de nulidade que o compilador grava fazem o papel do {@code java..}.
     * Assim as regras de negócio são testadas sem subir nada e não mudam quando o framework muda.
     */
    @ArchTest
    public static final ArchRule DOMAIN_IS_PLAIN_JAVA = classes()
            .that().resideInAPackage("..domain..")
            .should().onlyDependOnClassesThat()
            .resideInAnyPackage("java..", "kotlin..", "org.jspecify..", "org.jetbrains.annotations..", "..domain..",
                    SHARED)
            .as("o domínio depende só de Java (ou Kotlin), de anotações de nulidade, do shared e do próprio domínio")
            .allowEmptyShould(true);

    /** Os casos de uso falam com a borda só por portas: nunca conhecem um adaptador ou a configuração. */
    @ArchTest
    public static final ArchRule APPLICATION_DOES_NOT_KNOW_ADAPTERS = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("..adapter..", "..config..")
            .as("a aplicação não depende de adaptadores nem da configuração")
            .allowEmptyShould(true);

    /**
     * O tempo vem de um {@link Clock} injetado, nunca do relógio do sistema.
     * Prazos de reserva, chamada da fila e prazo longo do PSP precisam ser testáveis
     * avançando um relógio falso, sem esperar de verdade. Só a configuração cria o relógio real.
     */
    @ArchTest
    public static final ArchRule TIME_COMES_FROM_INJECTED_CLOCK = noClasses()
            .that().resideOutsideOfPackage("..config..")
            .should().callMethod(Instant.class, "now")
            .orShould().callMethod(LocalDateTime.class, "now")
            .orShould().callMethod(LocalDate.class, "now")
            .orShould().callMethod(LocalTime.class, "now")
            .orShould().callMethod(ZonedDateTime.class, "now")
            .orShould().callMethod(OffsetDateTime.class, "now")
            .orShould().callMethod(System.class, "currentTimeMillis")
            .orShould().callMethod(Clock.class, "systemUTC")
            .orShould().callMethod(Clock.class, "systemDefaultZone")
            .as("o tempo vem de um Clock injetado (now(clock)), não do relógio do sistema")
            .allowEmptyShould(true);

    /**
     * Um módulo do principal usa outro só pelo pacote {@code api} dele (portas e eventos).
     * É o que mantém o checkout pronto para virar serviço: ninguém depende do interior dele.
     */
    @ArchTest
    public static final ArchRule MODULES_TALK_ONLY_THROUGH_API = modulesTalkOnlyThroughApi(PRINCIPAL_ROOT);

    /** Versão parametrizada pela raiz dos módulos, para ser testada com classes de exemplo. */
    public static ArchRule modulesTalkOnlyThroughApi(String root) {
        return classes()
                .that().resideInAPackage(root + "..")
                .should(onlyUseOtherModulesThroughApi(root))
                .as("um módulo usa outro só pelo pacote api dele")
                .allowEmptyShould(true);
    }

    private static ArchCondition<JavaClass> onlyUseOtherModulesThroughApi(String root) {
        return new ArchCondition<>("usar outros módulos só pelo pacote api") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String from = moduleOf(origin.getPackageName(), root);
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    String targetPackage = dependency.getTargetClass().getPackageName();
                    String to = moduleOf(targetPackage, root);
                    boolean otherModule = to != null && !to.equals(from);
                    boolean throughApi = targetPackage.equals(root + "." + to + ".api")
                            || targetPackage.startsWith(root + "." + to + ".api.");
                    if (otherModule && !throughApi) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    /** Nome do módulo ({@code catalog} em {@code <root>.catalog.domain}), ou null fora dos módulos. */
    private static @Nullable String moduleOf(String packageName, String root) {
        if (!packageName.startsWith(root + ".")) {
            return null;
        }
        String rest = packageName.substring(root.length() + 1);
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }
}
