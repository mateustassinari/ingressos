package br.com.ingressos.principal;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import br.com.ingressos.architecture.ArchitectureRules;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.web.client.RestClient;

/** Roda as regras de arquitetura comuns sobre o código de produção deste serviço. */
@AnalyzeClasses(packages = "br.com.ingressos.principal", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchTests RULES = ArchTests.in(ArchitectureRules.class);

    /** Quem monta o cliente diz se do outro lado está um serviço nosso ou uma empresa de fora (ADR 15). */
    @ArchTest
    static final ArchRule HTTP_CLIENTS_COME_FROM_TRACED_HTTP = noClasses()
            .should().callMethod(RestClient.class, "builder")
            .orShould().callMethod(RestClient.class, "create")
            .orShould().callMethod(RestClient.class, "create", String.class)
            .because("todo cliente HTTP precisa sair do TracedHttp, que cuida do rastro");
}
