package br.com.ingressos.notification

import br.com.ingressos.architecture.ArchitectureRules
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.junit.ArchTests

/** Roda as regras de arquitetura comuns sobre o código de produção deste serviço. */
@AnalyzeClasses(packages = ["br.com.ingressos.notification"], importOptions = [ImportOption.DoNotIncludeTests::class])
class ArchitectureTest {

    companion object {
        @ArchTest
        @JvmField
        val RULES: ArchTests = ArchTests.`in`(ArchitectureRules::class.java)
    }
}
